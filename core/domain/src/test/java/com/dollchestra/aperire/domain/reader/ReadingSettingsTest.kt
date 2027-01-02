package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingSettingsTest {

    @Test
    fun defaultSettings_haveExpectedDefaults() {
        val settings = ReadingSettings()
        assertEquals(PageMode.Paged, settings.pageMode)
        assertEquals(WritingMode.Auto, settings.writingMode)
        assertEquals(PageTurnAnimation.Slide, settings.pageTurnAnimation)
        assertEquals(PagedColumnMode.Auto, settings.pagedColumnMode)
        assertEquals(0.9f, settings.scrollStepFraction)

        assertTrue(settings.tapSidesToTurn)
        assertFalse(settings.swapTapZones)
        assertFalse(settings.oneHandedMode)
        assertFalse(settings.tapInstantTurn)
        assertEquals(TapZoneLayout.LeftRight, settings.tapZoneLayout)
        assertEquals(96f, DampedPullSensitivity.Low.thresholdDp, 0.001f)
        assertEquals(72f, DampedPullSensitivity.Medium.thresholdDp, 0.001f)
        assertEquals(56f, DampedPullSensitivity.High.thresholdDp, 0.001f)

        assertEquals(0.33f, settings.customTapGridX1)
        assertEquals(0.67f, settings.customTapGridX2)
        assertEquals(0.33f, settings.customTapGridY1)
        assertEquals(0.67f, settings.customTapGridY2)
        assertEquals(DEFAULT_CUSTOM_TAP_GRID_ACTIONS, settings.customTapGridActions)

        assertEquals(5, settings.autoTurnIntervalSeconds)
        assertEquals(AutoScrollMode.Continuous, settings.autoScrollMode)
        assertEquals(1.5f, settings.autoScrollLinesPerSec, 0.001f)
        assertEquals(
            1.5f * settings.fontSizeSp * settings.lineHeightMultiplier,
            settings.resolvedAutoScrollSpeedPxPerSec,
            0.01f
        )
        assertTrue(settings.autoTurnKeepScreenOn)
        assertTrue(settings.autoTurnShowProgress)
        assertFalse(settings.autoTurnVolumeKeySpeed)
        assertTrue(settings.autoTurnHoldToPause)
        assertFalse(settings.usesContinuousAutoScroll)
        assertEquals(DoubleTapAction.None, settings.doubleTapAction)

        assertTrue(settings.volumeKeyTurn)
        assertFalse(settings.reverseVolumeKeys)
        assertFalse(settings.hapticFeedback)
        assertTrue(settings.boundaryHapticFeedback)
        assertTrue(settings.keepScreenOn)
        assertFalse(settings.showSystemStatusBar)

        // Typography defaults
        assertFalse(settings.overrideBookFont)
        assertEquals("system", settings.fontPreset)
        assertTrue(settings.fallbackFontPresets.isEmpty())
        assertTrue(settings.customFonts.isEmpty())
        assertEquals("", settings.customFontSpecimenText)
        assertEquals(400, settings.fontWeight)
        assertFalse(settings.overrideBookLayout)
        assertEquals(0f, settings.letterSpacingSp)
        assertEquals(0f, settings.wordSpacingSp)
        assertEquals(2f, settings.indentChars)
        assertEquals(TextAlignMode.Auto, settings.textAlign)
        assertTrue(settings.isHyphenationEnabled)
        assertFalse(settings.collapseBlankLines)
        assertTrue(settings.disabledCssFilters.isEmpty())
        assertFalse(settings.hasCustomTypography())

        // Status Bar defaults
        assertEquals(
            listOf(StatusBarComponent.ChapterTitle, StatusBarComponent.ChapterPages),
            settings.headerLeftComponents
        )
        assertTrue(settings.headerCenterComponents.isEmpty())
        assertTrue(settings.headerRightComponents.isEmpty())
        assertEquals(
            listOf(StatusBarComponent.Time, StatusBarComponent.Battery),
            settings.footerLeftComponents
        )
        assertTrue(settings.footerCenterComponents.isEmpty())
        assertEquals(
            listOf(StatusBarComponent.ReadingProgress),
            settings.footerRightComponents
        )
        assertEquals(11f, settings.statusBarFontSizeSp)
        assertFalse(settings.statusBarFollowBookFont)
        assertTrue(settings.statusBarDimmed)
        assertEquals(BatteryVariant.IconOnly, settings.batteryVariant)
        assertEquals(ChapterPagesVariant.CurrentAndTotal, settings.chapterPagesVariant)
        assertEquals(ProgressVariant.TotalPercentage, settings.progressVariant)
        assertEquals(TimeRemainingVariant.Chapter, settings.timeRemainingVariant)
        assertEquals(ReadingTimerVariant.Session, settings.readingTimerVariant)
        assertEquals(800, settings.standardPageCharCount)
        assertEquals(StatusBarLayoutPreset.Standard, settings.matchedStatusBarPreset())

        // Page & Theme defaults
        assertEquals(24f, settings.pagePaddingTopDp)
        assertEquals(24f, settings.pagePaddingBottomDp)
        assertEquals(24f, settings.pagePaddingLeftDp)
        assertEquals(24f, settings.pagePaddingRightDp)
        assertEquals(56f, settings.verticalPagePaddingTopDp)
        assertEquals(56f, settings.verticalPagePaddingBottomDp)
        assertEquals(16f, settings.verticalPagePaddingLeftDp)
        assertEquals(16f, settings.verticalPagePaddingRightDp)
        assertEquals(ReadingSettings.MONET_THEME_ID, settings.selectedThemeId)
        assertTrue(settings.customThemes.isEmpty())
        assertEquals(com.dollchestra.aperire.domain.system.DarkModePreference.System, settings.themeMode)
    }

    @Test
    fun resolveEffectivePageMargins_separatesHorizontalAndVerticalAndCapsLandscapeVertical() {
        val settings = ReadingSettings.DEFAULT
        val portraitVertical = settings.resolveEffectivePageMargins(
            isVertical = true,
            viewportWidthDp = 411f,
            viewportHeightDp = 915f
        )
        assertEquals(PageMargins(56f, 56f, 16f, 16f), portraitVertical)

        val landscapeVertical = settings.resolveEffectivePageMargins(
            isVertical = true,
            viewportWidthDp = 1280f,
            viewportHeightDp = 800f
        )
        assertEquals(PageMargins(40f, 40f, 16f, 16f), landscapeVertical)

        val compactVertical = settings.copy(
            verticalPagePaddingTopDp = 12f,
            verticalPagePaddingBottomDp = 12f
        ).resolveEffectivePageMargins(
            isVertical = true,
            viewportWidthDp = 1280f,
            viewportHeightDp = 800f
        )
        assertEquals(PageMargins(12f, 12f, 16f, 16f), compactVertical)

        val horizontal = settings.resolveEffectivePageMargins(
            isVertical = false,
            viewportWidthDp = 1280f,
            viewportHeightDp = 800f
        )
        assertEquals(PageMargins(24f, 24f, 24f, 24f), horizontal)
    }

    @Test
    fun enums_haveCorrectValues() {
        assertEquals(listOf(PageMode.Paged, PageMode.Scroll), PageMode.entries)
        assertEquals(listOf(WritingMode.Auto, WritingMode.Horizontal, WritingMode.VerticalRtl), WritingMode.entries)
        assertEquals(
            listOf(
                PageTurnAnimation.Slide,
                PageTurnAnimation.Cover,
                PageTurnAnimation.Fade,
                PageTurnAnimation.Curl,
                PageTurnAnimation.None
            ),
            PageTurnAnimation.entries
        )
        assertTrue(PageTurnAnimation.Slide.usesNativeSnapshot)
        assertTrue(PageTurnAnimation.Cover.usesNativeSnapshot)
        assertTrue(PageTurnAnimation.Fade.usesNativeSnapshot)
        assertTrue(PageTurnAnimation.Curl.usesNativeSnapshot)
        assertFalse(PageTurnAnimation.None.usesNativeSnapshot)
        assertEquals(
            listOf(PagedColumnMode.Auto, PagedColumnMode.Single, PagedColumnMode.Double),
            PagedColumnMode.entries
        )
        assertEquals(
            listOf(
                TapZoneLayout.LeftRight,
                TapZoneLayout.UpDown,
                TapZoneLayout.EdgeOnly,
                TapZoneLayout.RightHandedL,
                TapZoneLayout.LeftHandedL,
                TapZoneLayout.Custom
            ),
            TapZoneLayout.entries
        )
        assertEquals(
            listOf(
                ReaderTapAction.None,
                ReaderTapAction.PrevPage,
                ReaderTapAction.NextPage,
                ReaderTapAction.ToggleControls,
                ReaderTapAction.ToggleBookmark,
                ReaderTapAction.ToggleTheme,
                ReaderTapAction.ToggleTts,
                ReaderTapAction.ToggleAutoTurn
            ),
            ReaderTapAction.entries
        )
        assertEquals(
            listOf(DoubleTapAction.None, DoubleTapAction.ToggleBookmark, DoubleTapAction.ToggleAutoTurn, DoubleTapAction.ToggleTheme),
            DoubleTapAction.entries
        )
        assertEquals(
            listOf(
                StatusBarComponent.BookTitle,
                StatusBarComponent.ChapterTitle,
                StatusBarComponent.ChapterPages,
                StatusBarComponent.ReadingProgress,
                StatusBarComponent.TimeRemaining,
                StatusBarComponent.ReadingTimer,
                StatusBarComponent.Time,
                StatusBarComponent.Battery
            ),
            StatusBarComponent.entries
        )
        assertEquals(
            listOf(
                StatusBarSlot.HeaderLeft, StatusBarSlot.HeaderCenter, StatusBarSlot.HeaderRight,
                StatusBarSlot.FooterLeft, StatusBarSlot.FooterCenter, StatusBarSlot.FooterRight
            ),
            StatusBarSlot.entries
        )
        assertEquals(
            listOf(BatteryVariant.IconOnly, BatteryVariant.PercentageOnly, BatteryVariant.IconAndPercentage),
            BatteryVariant.entries
        )
        assertEquals(
            listOf(ChapterPagesVariant.CurrentAndTotal, ChapterPagesVariant.Remaining),
            ChapterPagesVariant.entries
        )
        assertEquals(
            listOf(
                ProgressVariant.TotalPercentage,
                ProgressVariant.TotalChapters,
                ProgressVariant.StandardPages
            ),
            ProgressVariant.entries
        )
        assertEquals(
            listOf(TimeRemainingVariant.Chapter, TimeRemainingVariant.Book),
            TimeRemainingVariant.entries
        )
        assertEquals(
            listOf(ReadingTimerVariant.Session, ReadingTimerVariant.Today),
            ReadingTimerVariant.entries
        )
        assertEquals(
            listOf(
                StatusBarLayoutPreset.Standard,
                StatusBarLayoutPreset.Book,
                StatusBarLayoutPreset.Minimal,
                StatusBarLayoutPreset.Clean
            ),
            StatusBarLayoutPreset.entries
        )
        assertEquals(listOf(TextAlignMode.Auto, TextAlignMode.Justify, TextAlignMode.Left), TextAlignMode.entries)
    }

    @Test
    fun statusBarPresetsAndSlotNormalization_enforcesLimitAndDedup() {
        val base = ReadingSettings()
        val bookPreset = base.withStatusBarPreset(StatusBarLayoutPreset.Book)
        assertEquals(StatusBarLayoutPreset.Book, bookPreset.matchedStatusBarPreset())
        assertTrue(bookPreset.hasStatusBarComponent(StatusBarComponent.BookTitle))
        assertFalse(bookPreset.hasStatusBarComponent(StatusBarComponent.Battery))

        val normalized = bookPreset.withSlotComponents(
            StatusBarSlot.HeaderLeft,
            listOf(
                StatusBarComponent.BookTitle,
                StatusBarComponent.BookTitle,
                StatusBarComponent.ChapterTitle,
                StatusBarComponent.Time
            )
        )
        assertEquals(
            listOf(StatusBarComponent.BookTitle, StatusBarComponent.ChapterTitle),
            normalized.headerLeftComponents
        )
        assertEquals(null, normalized.matchedStatusBarPreset())

        val clean = normalized.withStatusBarPreset(StatusBarLayoutPreset.Clean)
        assertEquals(StatusBarLayoutPreset.Clean, clean.matchedStatusBarPreset())
        assertFalse(clean.hasHeaderContent)
        assertFalse(clean.hasFooterContent)
    }

    @Test
    fun bookCssStyleFilter_hasExpectedEntries() {
        assertEquals(6, BookCssStyleFilter.entries.size)
    }

    @Test
    fun pageModeUpdateAndMutualExclusivity() {
        val initial = ReadingSettings()
        assertEquals(PageMode.Paged, initial.pageMode)

        val scroll = initial.copy(
            pageMode = PageMode.Scroll,
            scrollStepFraction = 0.6f
        )
        assertEquals(PageMode.Scroll, scroll.pageMode)
        assertEquals(0.6f, scroll.scrollStepFraction)

        val paged = scroll.copy(
            pageMode = PageMode.Paged,
            pageTurnAnimation = PageTurnAnimation.Cover,
            pagedColumnMode = PagedColumnMode.Double
        )
        assertEquals(PageMode.Paged, paged.pageMode)
        assertEquals(PageTurnAnimation.Cover, paged.pageTurnAnimation)
        assertEquals(PagedColumnMode.Double, paged.pagedColumnMode)
    }

    @Test
    fun resolvedWritingLayout_autoAndExplicitModes() {
        assertEquals(
            ResolvedWritingLayout.HORIZONTAL_LTR,
            ResolvedWritingLayout.resolve(WritingMode.Auto, null, null)
        )
        assertEquals(
            ResolvedWritingLayout.VERTICAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.Auto, null, "rtl")
        )
        assertEquals(
            ResolvedWritingLayout.VERTICAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.Auto, "vertical-rl", null)
        )
        assertEquals(
            ResolvedWritingLayout.HORIZONTAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.Auto, "horizontal-tb", "rtl")
        )
        assertEquals(
            ResolvedWritingLayout.HORIZONTAL_LTR,
            ResolvedWritingLayout.resolve(WritingMode.Horizontal, "vertical-rl", "rtl")
        )
        assertEquals(
            ResolvedWritingLayout.VERTICAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.VerticalRtl, "horizontal-tb", "ltr")
        )
        assertEquals(
            ResolvedWritingLayout.HORIZONTAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.Auto, null, "rtl", "ar")
        )
        assertEquals(
            ResolvedWritingLayout.VERTICAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.Auto, null, "rtl", "ja")
        )
        assertEquals(
            ResolvedWritingLayout.HORIZONTAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.Auto, null, null, "he")
        )
        assertEquals(
            ResolvedWritingLayout.HORIZONTAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.Horizontal, null, "rtl", "ar")
        )
        assertEquals(
            ResolvedWritingLayout.HORIZONTAL_LTR,
            ResolvedWritingLayout.resolve(WritingMode.Horizontal, "vertical-rl", "rtl", "ja")
        )
    }

    @Test
    fun controlsFeedbackAndGesturesUpdate() {
        val initial = ReadingSettings()

        val updated = initial.copy(
            tapSidesToTurn = true,
            swapTapZones = true,
            oneHandedMode = true,
            tapZoneLayout = TapZoneLayout.UpDown,
            pageMode = PageMode.Scroll,
            autoTurnIntervalSeconds = 10,
            autoScrollMode = AutoScrollMode.Continuous,
            autoScrollLinesPerSec = 2.4f,
            autoTurnKeepScreenOn = false,
            autoTurnShowProgress = false,
            autoTurnVolumeKeySpeed = true,
            autoTurnHoldToPause = false,
            doubleTapAction = DoubleTapAction.ToggleBookmark,
            volumeKeyTurn = true,
            reverseVolumeKeys = true,
            hapticFeedback = true,
            boundaryHapticFeedback = false,
            keepScreenOn = false,
            showSystemStatusBar = true
        )

        assertTrue(updated.tapSidesToTurn)
        assertTrue(updated.swapTapZones)
        assertTrue(updated.oneHandedMode)
        assertEquals(TapZoneLayout.UpDown, updated.tapZoneLayout)
        assertEquals(10, updated.autoTurnIntervalSeconds)
        assertEquals(AutoScrollMode.Continuous, updated.autoScrollMode)
        assertEquals(2.4f, updated.autoScrollLinesPerSec, 0.001f)
        assertFalse(updated.autoTurnKeepScreenOn)
        assertFalse(updated.autoTurnShowProgress)
        assertTrue(updated.autoTurnVolumeKeySpeed)
        assertFalse(updated.autoTurnHoldToPause)
        assertTrue(updated.usesContinuousAutoScroll)
        assertEquals(DoubleTapAction.ToggleBookmark, updated.doubleTapAction)
        assertTrue(updated.volumeKeyTurn)
        assertTrue(updated.reverseVolumeKeys)
        assertTrue(updated.hapticFeedback)
        assertFalse(updated.boundaryHapticFeedback)
        assertFalse(updated.keepScreenOn)
        assertTrue(updated.showSystemStatusBar)
    }

    @Test
    fun resetTypography_restoresDefaultsWhilePreservingAssetsAndOtherSections() {
        val importedFont = CustomFontItem(
            id = "custom_1",
            name = "Literata",
            fileName = "font_1.ttf",
            fileSize = 2048L
        )
        val customized = ReadingSettings(
            fontSizeSp = 24f,
            fontWeight = 600,
            overrideBookFont = true,
            fontPreset = "custom_1",
            fallbackFontPresets = listOf("serif"),
            customFonts = listOf(importedFont),
            customFontSpecimenText = "Custom preview",
            overrideBookLayout = true,
            lineHeightMultiplier = 2.0f,
            paragraphSpacingDp = 20f,
            letterSpacingSp = 1.5f,
            wordSpacingSp = 2.0f,
            indentChars = 0f,
            textAlign = TextAlignMode.Left,
            isHyphenationEnabled = false,
            collapseBlankLines = true,
            disabledCssFilters = setOf(BookCssStyleFilter.Colors, BookCssStyleFilter.Margins),
            selectedThemeId = "deep_sea",
            pagePaddingTopDp = 40f
        )

        assertTrue(customized.hasCustomTypography())

        val reset = customized.withResetTypography()
        assertFalse(reset.hasCustomTypography())
        assertEquals(ReadingSettings.DEFAULT.fontSizeSp, reset.fontSizeSp)
        assertEquals(ReadingSettings.DEFAULT.fontPreset, reset.fontPreset)
        assertTrue(reset.fallbackFontPresets.isEmpty())
        assertFalse(reset.collapseBlankLines)
        assertTrue(reset.disabledCssFilters.isEmpty())
        assertEquals(listOf(importedFont), reset.customFonts)
        assertEquals("Custom preview", reset.customFontSpecimenText)
        assertEquals("deep_sea", reset.selectedThemeId)
        assertEquals(40f, reset.pagePaddingTopDp)
    }

    @Test
    fun resetStatusBar_restoresStatusBarDefaultsWhilePreservingOtherSections() {
        val customized = ReadingSettings(
            fontSizeSp = 24f,
            selectedThemeId = "deep_sea",
            statusBarFontSizeSp = 14f,
            statusBarFollowBookFont = true,
            statusBarDimmed = false,
            batteryVariant = BatteryVariant.IconAndPercentage,
            chapterPagesVariant = ChapterPagesVariant.Remaining,
            progressVariant = ProgressVariant.StandardPages,
            timeRemainingVariant = TimeRemainingVariant.Book,
            readingTimerVariant = ReadingTimerVariant.Today,
            standardPageCharCount = 1200,
            leftEdgeComponents = listOf(SideEdgeComponent.JumpTrail, SideEdgeComponent.ChapterEdgeRail),
            rightEdgeComponents = listOf(SideEdgeComponent.EdgeBrightness),
            jumpTrailDisplayMode = JumpTrailDisplayMode.Always,
            chapterEdgeRailMode = ChapterEdgeRailMode.OnDrag
        ).withStatusBarPreset(StatusBarLayoutPreset.Clean)

        val reset = customized.withResetStatusBar()
        assertEquals(ReadingSettings.DEFAULT.headerLeftComponents, reset.headerLeftComponents)
        assertEquals(ReadingSettings.DEFAULT.footerLeftComponents, reset.footerLeftComponents)
        assertEquals(ReadingSettings.DEFAULT.footerRightComponents, reset.footerRightComponents)
        assertEquals(ReadingSettings.DEFAULT.statusBarFontSizeSp, reset.statusBarFontSizeSp, 0.001f)
        assertFalse(reset.statusBarFollowBookFont)
        assertTrue(reset.statusBarDimmed)
        assertEquals(ReadingSettings.DEFAULT.batteryVariant, reset.batteryVariant)
        assertEquals(ReadingSettings.DEFAULT.chapterPagesVariant, reset.chapterPagesVariant)
        assertEquals(ReadingSettings.DEFAULT.progressVariant, reset.progressVariant)
        assertEquals(ReadingSettings.DEFAULT.timeRemainingVariant, reset.timeRemainingVariant)
        assertEquals(ReadingSettings.DEFAULT.readingTimerVariant, reset.readingTimerVariant)
        assertEquals(ReadingSettings.DEFAULT.standardPageCharCount, reset.standardPageCharCount)
        assertEquals(ReadingSettings.DEFAULT.leftEdgeComponents, reset.leftEdgeComponents)
        assertEquals(ReadingSettings.DEFAULT.rightEdgeComponents, reset.rightEdgeComponents)
        assertEquals(ReadingSettings.DEFAULT.jumpTrailDisplayMode, reset.jumpTrailDisplayMode)
        assertEquals(ReadingSettings.DEFAULT.chapterEdgeRailMode, reset.chapterEdgeRailMode)
        assertEquals(24f, reset.fontSizeSp, 0.001f)
        assertEquals("deep_sea", reset.selectedThemeId)
    }

    @Test
    fun sideEdgeSlots_swapDragGesturesMigrateJumpTrailAndKeepPresetsDecoupled() {
        val initial = ReadingSettings.DEFAULT
        assertEquals(SideEdgeSlot.Left, initial.sideOf(SideEdgeComponent.EdgeBrightness))
        assertTrue(initial.rightEdgeComponents.isEmpty())
        assertEquals(null, initial.sideOf(SideEdgeComponent.JumpTrail))
        assertEquals(null, initial.sideOf(SideEdgeComponent.ChapterEdgeRail))

        val populated = initial.copy(
            rightEdgeComponents = listOf(SideEdgeComponent.JumpTrail, SideEdgeComponent.ChapterEdgeRail)
        )

        // Selecting ChapterEdgeRail on Left swaps conflicting EdgeBrightness to Right
        val swapped = populated.toggleSideEdgeComponent(SideEdgeSlot.Left, SideEdgeComponent.ChapterEdgeRail)
        assertEquals(listOf(SideEdgeComponent.ChapterEdgeRail), swapped.leftEdgeComponents)
        assertEquals(
            listOf(SideEdgeComponent.JumpTrail, SideEdgeComponent.EdgeBrightness),
            swapped.rightEdgeComponents
        )
        assertEquals(StatusBarLayoutPreset.Standard, swapped.matchedStatusBarPreset())

        // Migrating JumpTrail to Left coexists with ChapterEdgeRail
        val migrated = swapped.toggleSideEdgeComponent(SideEdgeSlot.Left, SideEdgeComponent.JumpTrail)
        assertEquals(
            listOf(SideEdgeComponent.JumpTrail, SideEdgeComponent.ChapterEdgeRail),
            migrated.leftEdgeComponents
        )
        assertEquals(listOf(SideEdgeComponent.EdgeBrightness), migrated.rightEdgeComponents)

        // Applying a header/footer preset leaves side edges untouched
        val withCleanPreset = migrated.withStatusBarPreset(StatusBarLayoutPreset.Clean)
        assertEquals(migrated.leftEdgeComponents, withCleanPreset.leftEdgeComponents)
        assertEquals(migrated.rightEdgeComponents, withCleanPreset.rightEdgeComponents)

        // Toggling an active component removes it; clearing empties the slot
        val removed = migrated.toggleSideEdgeComponent(SideEdgeSlot.Left, SideEdgeComponent.ChapterEdgeRail)
        assertEquals(listOf(SideEdgeComponent.JumpTrail), removed.leftEdgeComponents)
        assertFalse(removed.hasSideEdgeComponent(SideEdgeComponent.ChapterEdgeRail))

        val cleared = removed.clearSideEdgeSlot(SideEdgeSlot.Right)
        assertTrue(cleared.rightEdgeComponents.isEmpty())
        assertFalse(cleared.hasSideEdgeComponent(SideEdgeComponent.EdgeBrightness))

        // Normalization enforces uniqueness and single drag gesture per side
        val (normLeft, normRight) = ReadingSettings.normalizeSideEdgeSlots(
            left = listOf(SideEdgeComponent.EdgeBrightness, SideEdgeComponent.ChapterEdgeRail, SideEdgeComponent.JumpTrail),
            right = listOf(SideEdgeComponent.EdgeBrightness, SideEdgeComponent.ChapterEdgeRail)
        )
        assertEquals(listOf(SideEdgeComponent.JumpTrail, SideEdgeComponent.EdgeBrightness), normLeft)
        assertEquals(listOf(SideEdgeComponent.ChapterEdgeRail), normRight)
    }
}
