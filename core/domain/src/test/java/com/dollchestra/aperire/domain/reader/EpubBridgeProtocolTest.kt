package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubBridgeProtocolTest {

    @Test
    fun testInboundCommandSerialization() {
        val configure = ReaderInboundCommand.ConfigureBook(
            bookUuid = "uuid-42",
            totalChapters = 12,
            minChapterIndex = 1,
            chapterUrlPrefix = "https://reader.aperire.local/books/uuid-42/__chapter/",
            language = "ru"
        )
        val configureJson = ReaderJson.encodeToString<ReaderInboundCommand>(configure)
        assertTrue(configureJson.contains("\"type\":\"CONFIGURE_BOOK\""))
        assertTrue(configureJson.contains("\"bookUuid\":\"uuid-42\""))
        assertTrue(configureJson.contains("\"totalChapters\":12"))
        assertTrue(configureJson.contains("\"chapterUrlPrefix\":\"https://reader.aperire.local/books/uuid-42/__chapter/\""))
        assertTrue(configureJson.contains("\"language\":\"ru\""))

        val resetJson = ReaderJson.encodeToString<ReaderInboundCommand>(ReaderInboundCommand.ResetStage())
        assertTrue(resetJson.contains("\"type\":\"RESET_STAGE\""))

        val navigate = ReaderInboundCommand.Navigate(
            requestId = 1001L,
            chapterIndex = 3,
            url = "https://reader.aperire.local/books/uuid-42/text/ch3.xhtml?__chapter=3",
            direction = NavigationDirection.JUMP,
            toEnd = false,
            initialProgress = 0.5f,
            initialCharOffset = 200
        )
        val navJson = ReaderJson.encodeToString<ReaderInboundCommand>(navigate)
        assertTrue(navJson.contains("\"requestId\":1001"))
        assertTrue(navJson.contains("\"direction\":\"jump\""))
        assertTrue(navJson.contains("\"type\":\"NAVIGATE\""))

        val setPageMode = ReaderInboundCommand.SetPageMode(
            mode = ReaderPageMode.SCROLL,
            writingMode = ReaderWritingMode.VERTICAL_RL,
            progression = ReaderProgression.RTL,
            animation = ReaderPageTurnAnimation.SLIDE,
            columnMode = ReaderPagedColumnMode.DOUBLE,
            scrollStepFraction = 0.75f
        )
        val modeJson = ReaderJson.encodeToString<ReaderInboundCommand>(setPageMode)
        assertTrue(modeJson.contains("\"type\":\"SET_PAGE_MODE\""))
        assertTrue(modeJson.contains("\"columnMode\":\"double\""))
        assertTrue(modeJson.contains("\"scrollStepFraction\":0.75"))
        assertTrue(modeJson.contains("\"mode\":\"scroll\""))
        assertTrue(modeJson.contains("\"writingMode\":\"vertical-rl\""))
        assertTrue(modeJson.contains("\"progression\":\"rtl\""))

        val applyPalette = ReaderInboundCommand.ApplyPalette(
            bgHex = "#121212",
            fgHex = "#E0E0E0",
            imgBrightness = 0.85f
        )
        val paletteJson = ReaderJson.encodeToString<ReaderInboundCommand>(applyPalette)
        assertTrue(paletteJson.contains("\"type\":\"APPLY_PALETTE\""))
        assertTrue(paletteJson.contains("\"bgHex\":\"#121212\""))
        assertTrue(paletteJson.contains("\"imgBrightness\":0.85"))

        val applyTypography = ReaderInboundCommand.ApplyTypography(
            fontSizePx = 20f,
            lineHeight = 1.8f,
            paraSpacingPx = 16f,
            fontFamily = "sans-serif",
            fontWeight = 500,
            letterSpacingPx = 0.5f,
            wordSpacingPx = 1f,
            indentEm = 2f,
            textAlign = ReaderTextAlign.LEFT,
            hyphens = ReaderHyphens.NONE,
            styleClasses = listOf("filter-colors")
        )
        val typoJson = ReaderJson.encodeToString<ReaderInboundCommand>(applyTypography)
        assertTrue(typoJson.contains("\"type\":\"APPLY_TYPOGRAPHY\""))
        assertTrue(typoJson.contains("\"fontSizePx\":20.0"))
        assertTrue(typoJson.contains("\"textAlign\":\"left\""))

        val updateGestures = ReaderInboundCommand.UpdateGestures(
            tapConfig = TapConfig(
                tapSidesToTurn = true,
                swapTapZones = true,
                oneHandedMode = false,
                tapZoneLayout = "edge_only",
                doubleTapAction = "toggle_bookmark"
            )
        )
        val gesturesJson = ReaderJson.encodeToString<ReaderInboundCommand>(updateGestures)
        assertTrue(gesturesJson.contains("\"type\":\"UPDATE_GESTURES\""))
        assertTrue(gesturesJson.contains("\"tapZoneLayout\":\"edge_only\""))
        assertTrue(gesturesJson.contains("\"doubleTapAction\":\"toggle_bookmark\""))
    }

    @Test
    fun testTapActionTokenParsing() {
        assertEquals(ReaderTapAction.ToggleTts, parseReaderTapActionToken("toggle_tts"))
    }

    @Test
    fun testTapConfigExtendedLayoutsAndActionsMapping() {
        val rightL = ReadingSettings(
            tapZoneLayout = TapZoneLayout.RightHandedL,
            tapInstantTurn = true
        ).toTapConfig()
        assertEquals("right_handed_l", rightL.tapZoneLayout)
        assertTrue(rightL.tapInstantTurn)

        val leftL = ReadingSettings(tapZoneLayout = TapZoneLayout.LeftHandedL).toTapConfig()
        assertEquals("left_handed_l", leftL.tapZoneLayout)
        assertFalse(leftL.tapInstantTurn)

        val custom = ReadingSettings(
            tapZoneLayout = TapZoneLayout.Custom,
            customTapGridActions = listOf(
                ReaderTapAction.None, ReaderTapAction.ToggleBookmark, ReaderTapAction.ToggleTheme,
                ReaderTapAction.PrevPage, ReaderTapAction.ToggleControls, ReaderTapAction.NextPage,
                ReaderTapAction.ToggleTts, ReaderTapAction.ToggleAutoTurn, ReaderTapAction.NextPage
            )
        ).toTapConfig()
        assertEquals(
            listOf("none", "toggle_bookmark", "toggle_theme", "prev", "toggle", "next", "toggle_tts", "toggle_auto_turn", "next"),
            custom.customTapGridActions
        )
    }

    @Test
    fun testTapConfigDoubleTapActionMapping() {
        val settingsNone = ReadingSettings(doubleTapAction = DoubleTapAction.None)
        assertEquals("none", settingsNone.toTapConfig().doubleTapAction)

        val settingsBookmark = ReadingSettings(doubleTapAction = DoubleTapAction.ToggleBookmark)
        assertEquals("toggle_bookmark", settingsBookmark.toTapConfig().doubleTapAction)

        val settingsAutoTurn = ReadingSettings(doubleTapAction = DoubleTapAction.ToggleAutoTurn)
        assertEquals("toggle_auto_turn", settingsAutoTurn.toTapConfig().doubleTapAction)

        val settingsTheme = ReadingSettings(doubleTapAction = DoubleTapAction.ToggleTheme)
        assertEquals("toggle_theme", settingsTheme.toTapConfig().doubleTapAction)
    }

    @Test
    fun testFontFamilyMapping() {
        assertEquals("sans-serif", EpubSliceMapper.mapFontFamily("noto_sans"))
        assertEquals("serif", EpubSliceMapper.mapFontFamily("noto_serif"))
        assertEquals("STKaiti, 'KaiTi', '楷体', cursive, serif", EpubSliceMapper.mapFontFamily("kaiti"))
        assertEquals("system-ui, -apple-system, sans-serif", EpubSliceMapper.mapFontFamily("system"))
        assertEquals("other", EpubSliceMapper.mapFontFamily("other"))
        assertEquals(
            "'custom_latin', 'custom_cjk', serif, sans-serif",
            EpubSliceMapper.mapFontFamily("custom_latin", listOf("custom_cjk", "custom_latin", "custom_cjk"))
        )
        assertEquals(
            "'custom_latin', serif, system-ui, -apple-system, sans-serif",
            EpubSliceMapper.mapFontFamily("custom_latin", listOf("serif", "system"))
        )
    }

    @Test
    fun testTextAlignMapping() {
        assertEquals(ReaderTextAlign.AUTO, EpubSliceMapper.mapTextAlign(TextAlignMode.Auto))
        assertEquals(ReaderTextAlign.LEFT, EpubSliceMapper.mapTextAlign(TextAlignMode.Left))
        assertEquals(ReaderTextAlign.JUSTIFY, EpubSliceMapper.mapTextAlign(TextAlignMode.Justify))
    }

    @Test
    fun testHyphensMapping() {
        assertEquals(ReaderHyphens.AUTO, EpubSliceMapper.mapHyphens(true))
        assertEquals(ReaderHyphens.NONE, EpubSliceMapper.mapHyphens(false))
    }

    @Test
    fun testStyleClassesMapping() {
        val classes = EpubSliceMapper.mapStyleClasses(
            overrideFont = true,
            overrideLayout = true,
            disabledCssFilters = setOf(
                BookCssStyleFilter.Colors,
                BookCssStyleFilter.Margins,
                BookCssStyleFilter.Alignment
            )
        )
        assertEquals(
            listOf("override-font", "override-layout", "align-auto", "filter-colors", "filter-margins", "filter-align"),
            classes
        )

        val defaultClasses = EpubSliceMapper.mapStyleClasses(
            overrideFont = false,
            overrideLayout = false,
            disabledCssFilters = emptySet()
        )
        assertEquals(listOf("align-auto"), defaultClasses)

        val emptyClasses = EpubSliceMapper.mapStyleClasses(
            overrideFont = false,
            overrideLayout = false,
            disabledCssFilters = emptySet(),
            textAlign = TextAlignMode.Justify
        )
        assertTrue(emptyClasses.isEmpty())
    }

    @Test
    fun testPageModeMapping() {
        assertEquals(ReaderPageMode.PAGED, EpubSliceMapper.mapPageMode(PageMode.Paged))
        assertEquals(ReaderPageMode.SCROLL, EpubSliceMapper.mapPageMode(PageMode.Scroll))
        assertEquals(ReaderWritingMode.HORIZONTAL_TB, EpubSliceMapper.mapWritingMode(WritingDirection.HorizontalTb))
        assertEquals(ReaderWritingMode.VERTICAL_RL, EpubSliceMapper.mapWritingMode(WritingDirection.VerticalRl))
        assertEquals(ReaderProgression.LTR, EpubSliceMapper.mapProgression(ReadingProgression.Ltr))
        assertEquals(ReaderProgression.RTL, EpubSliceMapper.mapProgression(ReadingProgression.Rtl))
    }

    @Test
    fun testPageTurnAnimationMapping() {
        assertEquals(ReaderPageTurnAnimation.SLIDE, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Slide))
        assertEquals(ReaderPageTurnAnimation.COVER, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Cover))
        assertEquals(ReaderPageTurnAnimation.FADE, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Fade))
        assertEquals(ReaderPageTurnAnimation.CURL, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Curl))
        assertEquals(ReaderPageTurnAnimation.NONE, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.None))
        assertEquals(ReaderPagedColumnMode.AUTO, EpubSliceMapper.mapPagedColumnMode(PagedColumnMode.Auto))
        assertEquals(ReaderPagedColumnMode.SINGLE, EpubSliceMapper.mapPagedColumnMode(PagedColumnMode.Single))
        assertEquals(ReaderPagedColumnMode.DOUBLE, EpubSliceMapper.mapPagedColumnMode(PagedColumnMode.Double))
    }

    @Test
    fun testTurnPageInstantSilentAndPageTurnRequestSerialization() {
        val cmd = ReaderInboundCommand.TurnPage(forward = true, instant = true, silent = true)
        val encoded = ReaderJson.encodeToString(ReaderInboundCommand.serializer(), cmd)
        assertTrue(encoded.contains("\"instant\":true"))
        assertTrue(encoded.contains("\"silent\":true"))
        val decoded = ReaderJson.decodeFromString(ReaderInboundCommand.serializer(), encoded)
        assertEquals(cmd, decoded)

        val autoScrollCmd = ReaderInboundCommand.SetAutoScroll(active = true, speedPxPerSec = 64f)
        val encodedAutoScroll = ReaderJson.encodeToString(ReaderInboundCommand.serializer(), autoScrollCmd)
        assertTrue(encodedAutoScroll.contains("\"type\":\"SET_AUTO_SCROLL\""))
        assertTrue(encodedAutoScroll.contains("\"active\":true"))
        assertEquals(autoScrollCmd, ReaderJson.decodeFromString(ReaderInboundCommand.serializer(), encodedAutoScroll))

        val request = ReaderJson.decodeFromString<ReaderOutboundEvent.PageTurnRequest>(
            """{"forward":false,"tapFractionX":0.12,"tapFractionY":0.74}"""
        )
        assertFalse(request.forward)
        assertEquals(0.12f, request.tapFractionX, 0.001f)
        assertEquals(0.74f, request.tapFractionY, 0.001f)
    }

    @Test
    fun testImageBrightnessMapping() {
        assertEquals(0.82f, EpubSliceMapper.mapImageBrightness(isDark = true), 0.001f)
        assertEquals(1.0f, EpubSliceMapper.mapImageBrightness(isDark = false), 0.001f)
    }

    @Test
    fun testSliceCommandCreation() {
        val settings = ReadingSettings(
            fontSizeSp = 20f,
            lineHeightMultiplier = 1.6f,
            fontPreset = "noto_serif",
            pageMode = PageMode.Paged,
            tapSidesToTurn = true
        )

        val paletteCmd = EpubSliceMapper.createPaletteCommand("#111111", "#EEEEEE", isDark = true)
        assertEquals("#111111", paletteCmd.bgHex)
        assertEquals("#EEEEEE", paletteCmd.fgHex)
        assertEquals(0.82f, paletteCmd.imgBrightness, 0.001f)

        val typographyCmd = EpubSliceMapper.createTypographyCommand(settings)
        assertEquals(20f, typographyCmd.fontSizePx, 0.001f)
        assertEquals(1.6f, typographyCmd.lineHeight, 0.001f)
        assertEquals("serif", typographyCmd.fontFamily)

        val pageModeCmd = EpubSliceMapper.createPageModeCommand(
            settings = settings.copy(
                pagedColumnMode = PagedColumnMode.Double,
                scrollStepFraction = 0.65f,
                scrollGuideLine = true
            ),
            resolvedLayout = ResolvedWritingLayout.VERTICAL_RTL
        )
        assertEquals(ReaderPageMode.PAGED, pageModeCmd.mode)
        assertEquals(ReaderWritingMode.VERTICAL_RL, pageModeCmd.writingMode)
        assertEquals(ReaderProgression.RTL, pageModeCmd.progression)
        assertEquals(ReaderPagedColumnMode.DOUBLE, pageModeCmd.columnMode)
        assertEquals(0.65f, pageModeCmd.scrollStepFraction, 0.001f)
        assertTrue(pageModeCmd.scrollGuideLine)

        val gesturesCmd = EpubSliceMapper.createGesturesCommand(settings)
        assertTrue(gesturesCmd.tapConfig.tapSidesToTurn)
    }

    @Test
    fun testChapterBundlePayloadSerialization() {
        val payload = ChapterBundlePayload(
            chapterIndex = 2,
            externalCssUrls = listOf("/books/uuid-42/Styles/main.css"),
            inlineCss = ".title { color: red; }",
            bodyClasses = listOf("calibre"),
            sectionHtml = "<section id=\"chapter-2\" class=\"mr-chapter\" data-chapter-index=\"2\"><p>Text</p></section>"
        )
        val encoded = ReaderJson.encodeToString(payload)
        val decoded = ReaderJson.decodeFromString<ChapterBundlePayload>(encoded)
        assertEquals(payload, decoded)
    }

    @Test
    fun testChapterBundleWireCodecDecodesAprbFrame() {
        val metaJson = """{"chapterIndex":4,"externalCssUrls":["/a.css"],"inlineCss":"","bodyClasses":[],""" +
            """"isFixedLayout":false,"viewportWidth":0,"viewportHeight":0,""" +
            """"preAnnotated":true,"hasInlineColors":false,"hasFootnoteCandidates":false,"hasStylesheetColors":false}"""
        val html = "<section id=\"chapter-4\" class=\"mr-chapter\"><p>\"Quoted\" &amp; 换行\n第二行</p></section>"
        val metaBytes = metaJson.toByteArray(Charsets.UTF_8)
        val htmlBytes = html.toByteArray(Charsets.UTF_8)
        val frame = ByteArray(8 + metaBytes.size + htmlBytes.size)
        frame[0] = 'A'.code.toByte()
        frame[1] = 'P'.code.toByte()
        frame[2] = 'R'.code.toByte()
        frame[3] = 'B'.code.toByte()
        frame[4] = (metaBytes.size and 0xFF).toByte()
        frame[5] = ((metaBytes.size ushr 8) and 0xFF).toByte()
        frame[6] = ((metaBytes.size ushr 16) and 0xFF).toByte()
        frame[7] = ((metaBytes.size ushr 24) and 0xFF).toByte()
        metaBytes.copyInto(frame, destinationOffset = 8)
        htmlBytes.copyInto(frame, destinationOffset = 8 + metaBytes.size)

        assertTrue(ChapterBundleWireCodec.isWireFormat(frame))
        val decoded = ChapterBundleWireCodec.decode(frame)
        assertEquals(4, decoded.chapterIndex)
        assertEquals(listOf("/a.css"), decoded.externalCssUrls)
        assertEquals(html, decoded.sectionHtml)
        assertTrue(decoded.preAnnotated)
        assertFalse(decoded.hasInlineColors)
        assertFalse(decoded.hasFootnoteCandidates)
        assertFalse(decoded.hasStylesheetColors)
    }

    @Test
    fun testComputeLayoutSignatureInvalidation() {
        val base = ReadingSettings()
        val baseSig = base.computeLayoutSignature()

        assertEquals(baseSig, base.copy(tapSidesToTurn = false).computeLayoutSignature())
        assertEquals(baseSig, base.copy(scrollGuideLine = true).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(fontSizeSp = 22f).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(pagedColumnMode = PagedColumnMode.Double).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(scrollStepFraction = 0.65f).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(overrideBookLayout = true).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(pagePaddingTopDp = 32f).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(pageMode = PageMode.Scroll).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(writingMode = WritingMode.VerticalRtl).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(fallbackFontPresets = listOf("serif")).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(collapseBlankLines = true).computeLayoutSignature())
    }

    @Test
    fun testSelectionProtocol() {
        val clearCmd = ReaderInboundCommand.ClearSelection
        val clearJson = ReaderJson.encodeToString<ReaderInboundCommand>(clearCmd)
        assertTrue(clearJson.contains("\"type\":\"CLEAR_SELECTION\""))
    }
}
