package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.data.parser.detectXmlDeclaredCharset
import com.dollchestra.aperire.data.parser.hasUtf8Bom
import com.dollchestra.aperire.data.parser.isValidUtf8
import java.io.IOException
import java.nio.charset.Charset
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

internal object Fb2XmlReader {

    private const val PROBE_BYTES = 4096

    fun resolveCharset(bytes: ByteArray): Charset {
        detectBomCharset(bytes)?.let { return it }
        val sampleLen = minOf(bytes.size, PROBE_BYTES)
        detectXmlDeclaredCharset(bytes, sampleLen)?.let { return it }
        return if (isValidUtf8(bytes, 0, sampleLen)) Charsets.UTF_8 else CHARSET_WINDOWS_1251
    }

    fun decode(bytes: ByteArray, charset: Charset): String {
        val bomLength = when {
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> 3
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> 2
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> 2
            else -> 0
        }
        val text = String(bytes, bomLength, bytes.size - bomLength, charset)
        return text.removePrefix("\uFEFF")
    }

    fun parseDocument(bytes: ByteArray, charset: Charset): Fb2Document {
        val text = stripDoctype(decode(bytes, charset))
        return try {
            parseWithPullParser(text)
        } catch (_: Throwable) {
            parseWithJsoupFallback(text)
        }
    }

    private fun parseWithPullParser(xml: String): Fb2Document {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
        }
        val parser = factory.newPullParser()
        parser.setInput(java.io.StringReader(xml))
        val root = PullNode("document", emptyMap())
        val stack = ArrayDeque<PullNode>()
        stack.addLast(root)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = localName(parser.name.orEmpty())
                    val attrs = LinkedHashMap<String, String>()
                    for (i in 0 until parser.attributeCount) {
                        val key = parser.getAttributeName(i)
                        val local = key.substringAfterLast(':')
                        val value = parser.getAttributeValue(i)
                        attrs[local] = value
                        if (key != local) attrs.putIfAbsent(key, value)
                    }
                    val node = PullNode(name, attrs)
                    stack.last().children.add(node)
                    stack.addLast(node)
                }
                XmlPullParser.END_TAG -> {
                    if (stack.size > 1) stack.removeLast()
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> {
                    val value = parser.text.orEmpty()
                    if (value.isNotEmpty()) stack.last().children.add(PullText(value))
                }
                else -> Unit
            }
            event = parser.next()
        }
        val rootNode = root.children.filterIsInstance<PullNode>().firstOrNull { it.tagName == "FictionBook" }
            ?: root.children.filterIsInstance<PullNode>().firstOrNull()
            ?: throw IOException("Failed to parse FB2 XML: FictionBook root missing")
        return Fb2Document(rootNode)
    }

    private fun stripDoctype(xml: String): String {
        val idx = xml.indexOf("<!DOCTYPE", ignoreCase = true)
        if (idx < 0) return xml
        var end = xml.indexOf('>', idx)
        if (end < 0) return xml
        val bracket = xml.indexOf('[', idx)
        if (bracket in idx until end) {
            val closeBracket = xml.indexOf(']', bracket)
            if (closeBracket < 0) return xml
            val close = xml.indexOf('>', closeBracket)
            if (close < 0) return xml
            end = close
        }
        return xml.substring(0, idx) + xml.substring(end + 1)
    }

    private fun parseWithJsoupFallback(xml: String): Fb2Document {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val rootElement = doc.selectFirst("*|FictionBook")
            ?: doc.selectFirst("FictionBook")
            ?: doc.children().firstOrNull()
            ?: throw IOException("Failed to parse FB2 XML: FictionBook root missing")
        return Fb2Document(JsoupNode(rootElement))
    }

    private fun localName(raw: String): String {
        val colon = raw.lastIndexOf(':')
        return if (colon >= 0) raw.substring(colon + 1) else raw
    }

    private fun detectBomCharset(bytes: ByteArray): Charset? {
        if (hasUtf8Bom(bytes)) return Charsets.UTF_8
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return Charsets.UTF_16BE
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return Charsets.UTF_16LE
        }
        return null
    }

    fun convertDocument(document: Fb2Document, binaries: Fb2BinaryIndex): Fb2ConvertedBook {
        val metadata = Fb2MetadataParser.parse(document)
        return Fb2HtmlConverter.convert(
            document = document,
            binaries = binaries,
            metadata = metadata,
            fallbackTitle = metadata.title.ifBlank { Fb2Archive.DEFAULT_FALLBACK_TITLE }
        )
    }

    private val CHARSET_WINDOWS_1251: Charset by lazy {
        runCatching { Charset.forName("windows-1251") }.getOrElse { Charsets.ISO_8859_1 }
    }
}

internal sealed class NXmlNode {
    abstract val children: MutableList<NXmlNode>
    abstract fun textContent(): String
    abstract fun childNodes(): List<NXmlNode>
    abstract fun elementChildren(): List<Fb2Node>
}

internal abstract class Fb2Node(
    val tagName: String,
    val attrs: Map<String, String>
) : NXmlNode() {
    open fun attr(name: String): String = attrs[name] ?: attrs.entries.firstOrNull {
        it.key.equals(name, ignoreCase = true) || it.key.endsWith(":$name", ignoreCase = true)
    }?.value.orEmpty()

    fun childNodesBy(name: String): List<Fb2Node> = elementChildren().filter { it.tagName == name }

    fun firstChild(name: String): Fb2Node? = elementChildren().firstOrNull { it.tagName == name }

    fun text(): String = textContent()
}

internal class PullNode(
    tagName: String,
    attrs: Map<String, String>
) : Fb2Node(tagName, attrs) {
    override val children: MutableList<NXmlNode> = ArrayList()

    override fun textContent(): String {
        val sb = StringBuilder()
        for (child in children) sb.append(child.textContent())
        return sb.toString()
    }

    override fun childNodes(): List<NXmlNode> = children
    override fun elementChildren(): List<Fb2Node> = children.filterIsInstance<Fb2Node>()
}

internal class PullText(val value: String) : NXmlNode() {
    override val children: MutableList<NXmlNode> = ArrayList()
    override fun textContent(): String = value
    override fun childNodes(): List<NXmlNode> = emptyList()
    override fun elementChildren(): List<Fb2Node> = emptyList()
}

internal class JsoupNode(private val el: Element) : Fb2Node(el.normalName(), emptyMap()) {
    override val children: MutableList<NXmlNode> by lazy {
        val list = ArrayList<NXmlNode>()
        for (node in el.childNodes()) {
            when (node) {
                is org.jsoup.nodes.Element -> list.add(JsoupNode(node))
                is org.jsoup.nodes.TextNode -> list.add(PullText(node.text()))
                is org.jsoup.nodes.CDataNode -> list.add(PullText(node.text()))
                else -> Unit
            }
        }
        list
    }

    override fun attr(name: String): String {
        val direct = el.attr(name)
        if (direct.isNotEmpty()) return direct
        return el.attributes().firstOrNull {
            it.key.equals(name, ignoreCase = true) || it.key.endsWith(":$name", ignoreCase = true)
        }?.value.orEmpty()
    }

    override fun textContent(): String = el.text()
    override fun childNodes(): List<NXmlNode> = children
    override fun elementChildren(): List<Fb2Node> = children.filterIsInstance<Fb2Node>()
}

internal class Fb2Document(val root: Fb2Node) {
    val description: Fb2Node? by lazy(LazyThreadSafetyMode.PUBLICATION) { root.firstChild("description") }
    val bodies: List<Fb2Node> by lazy(LazyThreadSafetyMode.PUBLICATION) { root.childNodesBy("body") }
    val binaries: List<Fb2Node> by lazy(LazyThreadSafetyMode.PUBLICATION) { root.childNodesBy("binary") }
}
