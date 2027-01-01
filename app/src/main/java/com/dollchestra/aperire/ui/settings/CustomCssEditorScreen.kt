package com.dollchestra.aperire.ui.settings

import android.graphics.Typeface
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.reader.settings.CssSaveResult
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsViewModel
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.textStyle
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import io.github.rosemoe.sora.widget.schemes.SchemeDarcula
import io.github.rosemoe.sora.widget.schemes.SchemeEclipse
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce

// region 0. Constants & Defaults

private object CustomCssEditorDefaults {
    const val DRAFT_DEBOUNCE_MS = 500L
    const val EDITOR_TEXT_SIZE_SP = 14f
    val SaveButtonEndPadding = 8.dp
    val SaveIconSize = 18.dp
    val SaveLabelStartPadding = 4.dp
    val ToolbarPaddingHorizontal = 8.dp
    val ToolbarPaddingVertical = 6.dp
    val SymbolGap = 6.dp
    val SymbolShape = RoundedCornerShape(8.dp)
    val SymbolPaddingHorizontal = 12.dp
    val SymbolPaddingVertical = 6.dp
    val SymbolTextSize = 14.sp
}

private const val DEFAULT_CSS_TEMPLATE = """/* Aperire - Custom Reader Stylesheet */

/* Body & typography layout */
body, p {
    line-height: 1.7;
    text-align: justify;
    margin-bottom: 0.8em;
}

/* Headings */
h1, h2, h3 {
    font-weight: bold;
    text-align: center;
    margin-top: 1.2em;
    margin-bottom: 0.6em;
}

/* Quotes */
blockquote {
    font-style: italic;
    opacity: 0.85;
    border-left: 3px solid currentColor;
    padding-left: 0.8em;
}

/* Inline emphasis */
em, strong {
    color: inherit;
}
"""

private val CSS_SYMBOLS = listOf("{", "}", ":", ";", ".", "#", "-", "%", "px", "em", "rem", "!", ",", "(", ")")

private class EditorInstanceHolder(var editor: CodeEditor? = null)

// endregion

// region 1. Screen Entry Point

@OptIn(FlowPreview::class)
@Composable
fun CustomCssEditorScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ReaderSettingsViewModel = viewModel()
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val isDark = MaterialTheme.colorScheme.isDark
    val colorScheme = remember(isDark) {
        if (isDark) SchemeDarcula() else SchemeEclipse()
    }
    val editorHolder = remember { EditorInstanceHolder() }
    var currentDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(currentDraft == null) }

    val savedToastMessage by rememberUpdatedState(stringResource(R.string.css_editor_saved_toast))
    val saveFailedToastMessage by rememberUpdatedState(stringResource(R.string.css_editor_save_failed))
    val resetToastMessage by rememberUpdatedState(stringResource(R.string.css_editor_reset_toast))

    LaunchedEffect(viewModel) {
        if (currentDraft == null) {
            val loaded = viewModel.loadCustomCss().ifBlank { DEFAULT_CSS_TEMPLATE }
            currentDraft = loaded
            isLoading = false
        }
    }

    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.cssSaveEvent.collect { event ->
                val message = when (event) {
                    CssSaveResult.Saved -> savedToastMessage
                    CssSaveResult.Reset -> {
                        currentDraft = DEFAULT_CSS_TEMPLATE
                        editorHolder.editor?.setText(DEFAULT_CSS_TEMPLATE)
                        resetToastMessage
                    }
                    CssSaveResult.Error -> saveFailedToastMessage
                }
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
            }
        }
    }

    val textChangeFlow = remember {
        MutableSharedFlow<Unit>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
    }

    LaunchedEffect(textChangeFlow) {
        textChangeFlow
            .debounce(CustomCssEditorDefaults.DRAFT_DEBOUNCE_MS)
            .collectLatest {
                editorHolder.editor?.let { editor ->
                    currentDraft = editor.text.toString()
                }
            }
    }

    AperireScaffold(
        title = stringResource(R.string.css_editor_title),
        onBack = onBack,
        contentWidth = AperireContentWidth.FullBleed,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        actions = {
            IconButton(
                onClick = { viewModel.resetCustomCss() },
                enabled = !isLoading
            ) {
                Icon(
                    imageVector = AperireIcons.RestartAlt,
                    contentDescription = stringResource(R.string.css_editor_reset)
                )
            }
            FilledTonalButton(
                onClick = {
                    val textToSave = editorHolder.editor?.text?.toString() ?: currentDraft.orEmpty()
                    currentDraft = textToSave
                    viewModel.saveCustomCss(textToSave)
                },
                enabled = !isLoading,
                modifier = Modifier.padding(end = CustomCssEditorDefaults.SaveButtonEndPadding)
            ) {
                Icon(
                    imageVector = AperireIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(CustomCssEditorDefaults.SaveIconSize)
                )
                Text(
                    text = stringResource(R.string.css_editor_save),
                    modifier = Modifier.padding(start = CustomCssEditorDefaults.SaveLabelStartPadding)
                )
            }
        },
        bottomBar = {
            CssSymbolToolbar(
                onInsertSymbol = { symbol ->
                    editorHolder.editor?.let { editor ->
                        val cursor = editor.cursor
                        editor.text.insert(cursor.leftLine, cursor.leftColumn, symbol)
                    }
                }
            )
        },
        featherEnabled = false,
        contentHorizontalPadding = 0.dp,
        contentTopSpacing = 0.dp,
        contentBottomSpacing = 0.dp,
        modifier = modifier,
    ) { innerPadding ->
        if (!isLoading) {
            AndroidView(
                factory = { ctx ->
                    CodeEditor(ctx).apply {
                        this.colorScheme = colorScheme
                        typefaceText = Typeface.MONOSPACE
                        isLineNumberEnabled = true
                        setTextSize(CustomCssEditorDefaults.EDITOR_TEXT_SIZE_SP)
                        setText(currentDraft ?: DEFAULT_CSS_TEMPLATE)
                        setEditorLanguage(SimpleCssLanguage())
                        subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                            textChangeFlow.tryEmit(Unit)
                        }
                        editorHolder.editor = this
                    }
                },
                update = { editor ->
                    if (editor.colorScheme !== colorScheme) {
                        editor.colorScheme = colorScheme
                    }
                },
                onRelease = { editor ->
                    currentDraft = editor.text.toString()
                    editor.release()
                    if (editorHolder.editor === editor) {
                        editorHolder.editor = null
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
    }
}

// endregion

// region 2. Supporting Toolbar Component

@Composable
private fun CssSymbolToolbar(
    onInsertSymbol: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(
                    horizontal = CustomCssEditorDefaults.ToolbarPaddingHorizontal,
                    vertical = CustomCssEditorDefaults.ToolbarPaddingVertical,
                ),
            horizontalArrangement = Arrangement.spacedBy(CustomCssEditorDefaults.SymbolGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CSS_SYMBOLS.forEach { symbol ->
                Surface(
                    onClick = { onInsertSymbol(symbol) },
                    shape = CustomCssEditorDefaults.SymbolShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Text(
                        text = symbol,
                        fontSize = CustomCssEditorDefaults.SymbolTextSize,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(
                            horizontal = CustomCssEditorDefaults.SymbolPaddingHorizontal,
                            vertical = CustomCssEditorDefaults.SymbolPaddingVertical,
                        )
                    )
                }
            }
        }
    }
}

@Preview(name = "CSS Symbol Toolbar Preview", showBackground = true)
@Composable
private fun CssSymbolToolbarPreview() {
    AperireTheme {
        CssSymbolToolbar(onInsertSymbol = {})
    }
}

// endregion

// region 3. Sora Editor CSS Lexical Analyzer

private class SimpleCssLanguage : EmptyLanguage() {
    private val analyzeManager = CssAnalyzeManager()

    override fun getAnalyzeManager(): AnalyzeManager = analyzeManager

    private class CssAnalyzeManager : SimpleAnalyzeManager<Unit>() {
        override fun analyze(
            content: StringBuilder,
            delegate: Delegate<Unit>
        ): Styles {
            val builder = MappedSpans.Builder()
            val length = content.length
            var lineIndex = 0
            var lineStart = 0
            var inComment = false

            while (lineStart < length) {
                if (delegate.isCancelled) return Styles(builder.build())

                var lineEnd = content.indexOf('\n', lineStart)
                if (lineEnd == -1) lineEnd = length
                val lineLength = lineEnd - lineStart

                if (lineLength == 0) {
                    builder.addIfNeeded(lineIndex, 0, textStyle(EditorColorScheme.TEXT_NORMAL))
                } else {
                    inComment = analyzeLine(
                        content = content,
                        builder = builder,
                        delegate = delegate,
                        lineIndex = lineIndex,
                        lineStart = lineStart,
                        lineEnd = lineEnd,
                        lineLength = lineLength,
                        initiallyInComment = inComment,
                    )
                    if (delegate.isCancelled) return Styles(builder.build())
                }

                lineIndex++
                lineStart = lineEnd + 1
            }

            return Styles(builder.build())
        }

        private fun analyzeLine(
            content: StringBuilder,
            builder: MappedSpans.Builder,
            delegate: Delegate<Unit>,
            lineIndex: Int,
            lineStart: Int,
            lineEnd: Int,
            lineLength: Int,
            initiallyInComment: Boolean,
        ): Boolean {
            var inComment = initiallyInComment
            var col = 0
            while (col < lineLength) {
                if (delegate.isCancelled) return inComment
                val globalIdx = lineStart + col

                if (inComment) {
                    val endIdx = indexOfSubstring(content, "*/", globalIdx, lineEnd)
                    builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.COMMENT, italic = true))
                    if (endIdx != -1) {
                        col = endIdx - lineStart + 2
                        inComment = false
                        resetNormalIfNeeded(builder, lineIndex, col, lineLength)
                    } else {
                        col = lineLength
                    }
                } else if (startsWithSubstring(content, "/*", globalIdx, lineEnd)) {
                    builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.COMMENT, italic = true))
                    inComment = true
                    col += 2
                } else {
                    col = scanToken(
                        content = content,
                        builder = builder,
                        lineIndex = lineIndex,
                        lineStart = lineStart,
                        lineEnd = lineEnd,
                        lineLength = lineLength,
                        startCol = col,
                    )
                }
            }
            return inComment
        }

        private fun scanToken(
            content: StringBuilder,
            builder: MappedSpans.Builder,
            lineIndex: Int,
            lineStart: Int,
            lineEnd: Int,
            lineLength: Int,
            startCol: Int,
        ): Int {
            var col = startCol
            val ch = content[lineStart + col]
            return when {
                ch == '{' || ch == '}' || ch == ';' || ch == ':' -> {
                    builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.OPERATOR))
                    col++
                    resetNormalIfNeeded(builder, lineIndex, col, lineLength)
                    col
                }
                ch == '#' || ch == '.' -> {
                    val colorId = if (ch == '#') EditorColorScheme.LITERAL else EditorColorScheme.ATTRIBUTE_NAME
                    builder.addIfNeeded(lineIndex, col, textStyle(colorId))
                    col++
                    while (col < lineLength && isIdentifierChar(content[lineStart + col])) {
                        col++
                    }
                    resetNormalIfNeeded(builder, lineIndex, col, lineLength)
                    col
                }
                ch == '"' || ch == '\'' -> scanString(content, builder, lineIndex, lineStart, lineLength, col, ch)
                isNumberStart(content, lineStart, lineLength, col, ch) ->
                    scanNumber(content, builder, lineIndex, lineStart, lineLength, col, ch)
                ch.isLetter() || ch == '-' || ch == '!' ->
                    scanWord(content, builder, lineIndex, lineStart, lineEnd, lineLength, col)
                else -> col + 1
            }
        }

        private fun scanString(
            content: StringBuilder,
            builder: MappedSpans.Builder,
            lineIndex: Int,
            lineStart: Int,
            lineLength: Int,
            startCol: Int,
            quote: Char,
        ): Int {
            var col = startCol
            builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.ATTRIBUTE_VALUE))
            col++
            while (col < lineLength && content[lineStart + col] != quote) {
                if (content[lineStart + col] == '\\' && col + 1 < lineLength) col++
                col++
            }
            if (col < lineLength) col++
            resetNormalIfNeeded(builder, lineIndex, col, lineLength)
            return col
        }

        private fun scanNumber(
            content: StringBuilder,
            builder: MappedSpans.Builder,
            lineIndex: Int,
            lineStart: Int,
            lineLength: Int,
            startCol: Int,
            ch: Char,
        ): Int {
            var col = startCol
            builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.LITERAL))
            if (ch == '-') col++
            while (col < lineLength && isNumberBodyChar(content[lineStart + col])) {
                col++
            }
            resetNormalIfNeeded(builder, lineIndex, col, lineLength)
            return col
        }

        private fun scanWord(
            content: StringBuilder,
            builder: MappedSpans.Builder,
            lineIndex: Int,
            lineStart: Int,
            lineEnd: Int,
            lineLength: Int,
            startCol: Int,
        ): Int {
            var col = startCol
            while (col < lineLength && (isIdentifierChar(content[lineStart + col]) || content[lineStart + col] == '!')) {
                col++
            }
            val word = content.substring(lineStart + startCol, lineStart + col)
            var nextNonSpace = lineStart + col
            while (nextNonSpace < lineEnd && (content[nextNonSpace] == ' ' || content[nextNonSpace] == '\t')) {
                nextNonSpace++
            }
            val isProperty = nextNonSpace < lineEnd && content[nextNonSpace] == ':'
            val colorId = when {
                word.startsWith("!") || isProperty -> EditorColorScheme.KEYWORD
                word in CSS_TAGS -> EditorColorScheme.HTML_TAG
                word in CSS_KEYWORDS -> EditorColorScheme.ATTRIBUTE_VALUE
                else -> EditorColorScheme.TEXT_NORMAL
            }
            builder.addIfNeeded(lineIndex, startCol, textStyle(colorId))
            resetNormalIfNeeded(builder, lineIndex, col, lineLength)
            return col
        }

        private fun resetNormalIfNeeded(
            builder: MappedSpans.Builder,
            lineIndex: Int,
            col: Int,
            lineLength: Int,
        ) {
            if (col < lineLength) {
                builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
            }
        }

        private fun isNumberStart(
            content: StringBuilder,
            lineStart: Int,
            lineLength: Int,
            col: Int,
            ch: Char,
        ): Boolean = ch.isDigit() || (ch == '-' && col + 1 < lineLength && content[lineStart + col + 1].isDigit())

        private fun isNumberBodyChar(c: Char): Boolean =
            c.isLetterOrDigit() || c == '.' || c == '%'

        private fun isIdentifierChar(c: Char): Boolean =
            c.isLetterOrDigit() || c == '-' || c == '_'

        private fun startsWithSubstring(sb: StringBuilder, prefix: String, start: Int, end: Int): Boolean {
            if (start + prefix.length > end) return false
            for (i in prefix.indices) {
                if (sb[start + i] != prefix[i]) return false
            }
            return true
        }

        private fun indexOfSubstring(sb: StringBuilder, target: String, start: Int, end: Int): Int {
            val limit = end - target.length
            for (i in start..limit) {
                var matched = true
                for (j in target.indices) {
                    if (sb[i + j] != target[j]) {
                        matched = false
                        break
                    }
                }
                if (matched) return i
            }
            return -1
        }
    }

    companion object {
        private val CSS_TAGS = setOf(
            "body", "p", "h1", "h2", "h3", "h4", "h5", "h6", "div", "span",
            "blockquote", "em", "strong", "a", "img", "ul", "ol", "li", "hr"
        )
        private val CSS_KEYWORDS = setOf(
            "inherit", "initial", "unset", "none", "auto", "bold", "italic",
            "normal", "sans-serif", "serif", "monospace", "center", "left",
            "right", "justify", "block", "inline", "inline-block", "flex", "grid"
        )
    }
}

// endregion
