package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.reader.FontClassification
import java.io.File
import uniffi.aperire_core.FfiFontClassification
import uniffi.aperire_core.parseFontMetadataFile

data class ParsedFontMetadata(
    val familyName: String?,
    val fullName: String?,
    val classification: FontClassification?,
    val isVariable: Boolean = false,
    val minWeight: Int = 400,
    val maxWeight: Int = 400,
    val nativeWeight: Int = 400
)

object OpenTypeParser {

    fun parse(file: File): ParsedFontMetadata {
        if (!file.exists() || !file.isFile || file.length() < 32) {
            return ParsedFontMetadata(null, null, null)
        }
        return runCatching {
            val raw = parseFontMetadataFile(file.absolutePath)
            ParsedFontMetadata(
                familyName = raw.familyName,
                fullName = raw.fullName,
                classification = raw.classification?.toDomain(),
                isVariable = raw.isVariable,
                minWeight = raw.minWeight.toInt(),
                maxWeight = raw.maxWeight.toInt(),
                nativeWeight = raw.nativeWeight.toInt(),
            )
        }.getOrDefault(ParsedFontMetadata(null, null, null))
    }

    private fun FfiFontClassification.toDomain(): FontClassification? = when (this) {
        FfiFontClassification.SERIF -> FontClassification.Serif
        FfiFontClassification.SANS_SERIF -> FontClassification.SansSerif
        FfiFontClassification.SCRIPT -> FontClassification.Script
        FfiFontClassification.MONOSPACE,
        FfiFontClassification.DISPLAY -> null
    }
}
