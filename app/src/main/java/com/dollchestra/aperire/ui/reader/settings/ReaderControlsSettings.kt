package com.dollchestra.aperire.ui.reader.settings

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ChapterTurnMode
import com.dollchestra.aperire.domain.reader.DEFAULT_CUSTOM_TAP_GRID_ACTIONS
import com.dollchestra.aperire.domain.reader.DampedPullSensitivity
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.PagedColumnMode
import com.dollchestra.aperire.domain.reader.PagedColumnTurnStep
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TapZoneLayout
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.DirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopEffect
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.StandaloneSegmentShape
import com.dollchestra.aperire.ui.designsystem.kit.SwitchTransition
import com.dollchestra.aperire.ui.designsystem.kit.fadeDuringSliderPeek
import com.dollchestra.aperire.ui.designsystem.kit.settingsSections
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.abs
import kotlin.math.roundToInt

// region 1. 入口与配置契约

private object ControlsDefaults {
    val ScrollStepFractionRange = ReadingSettings.MIN_SCROLL_STEP_FRACTION..ReadingSettings.MAX_SCROLL_STEP_FRACTION
    const val ScrollStepFractionStep = 0.05f

    const val GridMinBound = 0.12f
    const val GridMaxBound = 0.88f
    const val GridMinGap = 0.15f
    const val GridMinCellWeight = 0.05f
    const val GridCenterCellIndex = 4
    const val GridSnapThreshold = 0.015f
    const val GridModifiedEpsilon = 0.002f
    val GridSnapPoints = floatArrayOf(0.20f, 0.25f, 0.30f, 1f / 3f, 0.50f, 2f / 3f, 0.70f, 0.75f, 0.80f)
}

private val PageTurnAnimationOptions = listOf(
    PageTurnAnimation.Curl,
    PageTurnAnimation.Cover,
    PageTurnAnimation.Slide,
    PageTurnAnimation.Fade,
    PageTurnAnimation.None
)

private val CustomTapActionRows = listOf(
    listOf(
        ReaderTapAction.NextPage,
        ReaderTapAction.PrevPage,
        ReaderTapAction.ToggleControls,
        ReaderTapAction.None,
    ),
    listOf(
        ReaderTapAction.ToggleBookmark,
        ReaderTapAction.ToggleTheme,
        ReaderTapAction.ToggleTts,
        ReaderTapAction.ToggleAutoTurn,
    ),
)

@Composable
fun ReaderControlsSettings(
    modifier: Modifier = Modifier,
    viewModel: ReaderSettingsViewModel = viewModel(),
    isRtlReading: Boolean? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    scrollToTopController: DockScrollToTopController? = null,
    onScrollRemainingPx: (Float) -> Unit = {},
) {
    val settingsState = viewModel.settings.collectAsState()

    ControlsSettingsContent(
        settingsProvider = { settingsState.value },
        onAction = viewModel::onControlsAction,
        isRtlReading = isRtlReading,
        contentPadding = contentPadding,
        modifier = modifier,
        listState = listState,
        scrollToTopController = scrollToTopController,
        onScrollRemainingPx = onScrollRemainingPx,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ControlsSettingsContent(
    settingsProvider: () -> ReadingSettings,
    onAction: (ControlsAction) -> Unit,
    modifier: Modifier = Modifier,
    isRtlReading: Boolean? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    scrollToTopController: DockScrollToTopController? = null,
    onScrollRemainingPx: (Float) -> Unit = {},
) {
    DockScrollToTopEffect(
        controller = scrollToTopController,
        listState = listState,
        onRemainingDistancePx = onScrollRemainingPx,
    )

    val pageMode = rememberSetting(settingsProvider) { it.pageMode }
    val tapSidesToTurn = rememberSetting(settingsProvider) { it.tapSidesToTurn }
    val tapZoneLayout = rememberSetting(settingsProvider) { it.tapZoneLayout }
    val volumeKeyTurn = rememberSetting(settingsProvider) { it.volumeKeyTurn }
    val mouseWheelTurn = rememberSetting(settingsProvider) { it.mouseWheelTurn }
    var showCustomGridEditor by remember { mutableStateOf(false) }
    var showKeyboardShortcutsSheet by remember { mutableStateOf(false) }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.Top,
        modifier = modifier.fillMaxSize()
    ) {
        settingsSections {
            // --- 翻页方式与排版动效 ---
            section(
                keyPrefix = "page_mode",
                titleRes = R.string.reader_settings_page_mode
            ) {
                block(key = "motion_selector", contentType = "mode_selector") {
                    ButtonGroup(
                        items = PageMode.entries,
                        selectedItem = pageMode,
                        onItemSelected = { onAction(ControlsAction.SelectPageMode(it)) },
                        itemLabel = { mode ->
                            when (mode) {
                                PageMode.Paged -> stringResource(R.string.reader_settings_page_mode_paged)
                                PageMode.Scroll -> stringResource(R.string.reader_settings_page_mode_scroll)
                            }
                        },
                        itemIcon = { mode ->
                            when (mode) {
                                PageMode.Paged -> AperireIcons.ViewCarousel
                                PageMode.Scroll -> AperireIcons.ViewDay
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                block(
                    key = "motion_content",
                    contentType = "mode_segmented_group",
                    fadeDuringSliderPeek = false,
                ) {
                    DirectionalSwitchContent(
                        targetState = pageMode,
                        orderedItems = PageMode.entries,
                        transition = SwitchTransition.SharedAxis(clip = false),
                        label = "page_mode_content",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(StandaloneSegmentShape),
                    ) { mode ->
                        when (mode) {
                            PageMode.Paged -> {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(AperireListSpacing.BlockGap),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    val pageTurnAnimation = rememberSetting(settingsProvider) { it.pageTurnAnimation }
                                    val writingMode = rememberSetting(settingsProvider) { it.writingMode }
                                    val isRtl = isRtlReading ?: (writingMode == WritingMode.VerticalRtl)
                                    PageTurnAnimationSelectorItem(
                                        selectedAnimation = pageTurnAnimation,
                                        isRtl = isRtl,
                                        onSelectAnimation = { onAction(ControlsAction.SelectPageTurnAnimation(it)) }
                                    )

                                    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                                        item(key = "tapInstantTurn") {
                                            val tapInstantTurn = rememberSetting(settingsProvider) { it.tapInstantTurn }
                                            val isAnimAlreadyOff = pageTurnAnimation == PageTurnAnimation.None
                                            val isEnabled = tapSidesToTurn && !isAnimAlreadyOff
                                            SegmentedSwitchItem(
                                                title = stringResource(R.string.reader_settings_tap_instant_turn),
                                                subtitle = stringResource(
                                                    when {
                                                        !tapSidesToTurn -> R.string.reader_settings_tap_instant_turn_desc_tap_off
                                                        isAnimAlreadyOff -> R.string.reader_settings_tap_instant_turn_desc_no_anim
                                                        else -> R.string.reader_settings_tap_instant_turn_desc
                                                    }
                                                ),
                                                checked = tapInstantTurn,
                                                enabled = isEnabled,
                                                onCheckedChange = { onAction(ControlsAction.ToggleTapInstantTurn(it)) }
                                            )
                                        }

                                        item(key = "chapterTurnMode") {
                                            val chapterTurnMode = rememberSetting(settingsProvider) { it.chapterTurnMode }
                                            SegmentedDropdownItem(
                                                title = stringResource(R.string.reader_settings_chapter_turn_mode),
                                                subtitle = stringResource(
                                                    when (chapterTurnMode) {
                                                        ChapterTurnMode.DampedPull ->
                                                            R.string.reader_settings_chapter_turn_damped_pull_desc
                                                        ChapterTurnMode.Seamless ->
                                                            R.string.reader_settings_chapter_turn_seamless_desc
                                                    }
                                                ),
                                                selectedValue = chapterTurnMode,
                                                options = ChapterTurnMode.entries,
                                                onOptionSelected = { onAction(ControlsAction.SelectChapterTurnMode(it)) },
                                                labelProvider = { chapterMode ->
                                                    when (chapterMode) {
                                                        ChapterTurnMode.DampedPull ->
                                                            stringResource(R.string.reader_settings_chapter_turn_damped_pull)
                                                        ChapterTurnMode.Seamless ->
                                                            stringResource(R.string.reader_settings_chapter_turn_seamless)
                                                    }
                                                }
                                            )
                                        }

                                        item(key = "pagedColumnTurnStep") {
                                            val pagedColumnMode = rememberSetting(settingsProvider) { it.pagedColumnMode }
                                            val columnTurnStep = rememberSetting(settingsProvider) { it.pagedColumnTurnStep }
                                            val isColumnStepEnabled = writingMode != WritingMode.VerticalRtl &&
                                                pagedColumnMode != PagedColumnMode.Single
                                            val disabledSubtitle = when {
                                                writingMode == WritingMode.VerticalRtl ->
                                                    stringResource(R.string.reader_settings_column_turn_step_disabled_vertical)
                                                pagedColumnMode == PagedColumnMode.Single ->
                                                    stringResource(R.string.reader_settings_column_turn_step_disabled_single)
                                                else -> null
                                            }
                                            SegmentedDropdownItem(
                                                title = stringResource(R.string.reader_settings_column_turn_step),
                                                subtitle = disabledSubtitle,
                                                selectedValue = columnTurnStep,
                                                options = PagedColumnTurnStep.entries,
                                                enabled = isColumnStepEnabled,
                                                onOptionSelected = { onAction(ControlsAction.SelectPagedColumnTurnStep(it)) },
                                                labelProvider = { stepMode ->
                                                    when (stepMode) {
                                                        PagedColumnTurnStep.Spread ->
                                                            stringResource(R.string.reader_settings_column_turn_step_spread)
                                                        PagedColumnTurnStep.Column ->
                                                            stringResource(R.string.reader_settings_column_turn_step_column)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            PageMode.Scroll -> {
                                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                                    item(key = "scrollStepFraction") {
                                        val scrollStepFraction = rememberSetting(settingsProvider) { it.scrollStepFraction }
                                        SegmentedSliderItem(
                                            title = stringResource(R.string.reader_settings_scroll_step),
                                            valueBadgeText = stringResource(
                                                R.string.reader_settings_scroll_step_val,
                                                (scrollStepFraction * 100f).roundToInt()
                                            ),
                                            value = scrollStepFraction,
                                            onValueChange = { onAction(ControlsAction.SetScrollStepFraction(it)) },
                                            onValueChangeFinished = { onAction(ControlsAction.CommitControlsChanges) },
                                            valueRange = ControlsDefaults.ScrollStepFractionRange,
                                            step = ControlsDefaults.ScrollStepFractionStep,
                                            defaultValue = ReadingSettings.DEFAULT.scrollStepFraction,
                                            minLabel = stringResource(R.string.reader_settings_scroll_step_min),
                                            maxLabel = stringResource(R.string.reader_settings_scroll_step_max)
                                        )
                                    }

                                    item(key = "scrollGuideLine") {
                                        val scrollGuideLine = rememberSetting(settingsProvider) { it.scrollGuideLine }
                                        SegmentedSwitchItem(
                                            title = stringResource(R.string.reader_settings_scroll_guide_line),
                                            subtitle = stringResource(R.string.reader_settings_scroll_guide_line_desc),
                                            checked = scrollGuideLine,
                                            onCheckedChange = { onAction(ControlsAction.ToggleScrollGuideLine(it)) }
                                        )
                                    }

                                    item(key = "edgeFadeMask") {
                                        val edgeFadeMask = rememberSetting(settingsProvider) { it.edgeFadeMask }
                                        SegmentedSwitchItem(
                                            title = stringResource(R.string.reader_settings_edge_fade_mask),
                                            subtitle = stringResource(R.string.reader_settings_edge_fade_mask_desc),
                                            checked = edgeFadeMask,
                                            onCheckedChange = { onAction(ControlsAction.ToggleEdgeFadeMask(it)) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // --- 屏幕热区与点击映射 ---
            section(
                keyPrefix = "tap_zone",
                titleRes = R.string.reader_settings_section_page_turn
            ) {
                segmentedGroup(key = "master") {
                    item(key = "tapSidesToTurn") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_tap_sides_to_turn),
                            subtitle = stringResource(R.string.reader_settings_tap_sides_to_turn_desc),
                            checked = tapSidesToTurn,
                            onCheckedChange = { onAction(ControlsAction.ToggleTapSidesToTurn(it)) }
                        )
                    }
                }

                expandableBlock(
                    key = "tap_zone_details",
                    expanded = tapSidesToTurn,
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(AperireListSpacing.BlockGap),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val previewConfig = rememberSetting(settingsProvider) { it.toTapZonePreviewConfig() }
                        val isRtl = isRtlReading ?: (previewConfig.writingMode == WritingMode.VerticalRtl)
                        TapZoneCardGallery(
                            config = previewConfig,
                            isRtl = isRtl,
                            onSelectLayout = { onAction(ControlsAction.SelectTapZoneLayout(it)) },
                            onOpenCustomGridEditor = { showCustomGridEditor = true }
                        )

                        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                            expandableItem(
                                key = "editCustomTapGrid",
                                visible = tapZoneLayout == TapZoneLayout.Custom,
                            ) {
                                SegmentedNavigationItem(
                                    title = stringResource(R.string.reader_settings_tap_zone_edit_grid),
                                    subtitle = stringResource(R.string.reader_settings_tap_zone_edit_hint),
                                    icon = AperireIcons.Edit,
                                    onClick = { showCustomGridEditor = true }
                                )
                            }

                            item(key = "swapTapZones") {
                                val oneHandedMode = rememberSetting(settingsProvider) { it.oneHandedMode }
                                val swapTapZones = rememberSetting(settingsProvider) { it.swapTapZones }
                                val swapTitleRes = when (tapZoneLayout) {
                                    TapZoneLayout.UpDown -> R.string.reader_settings_swap_tap_zones_up_down
                                    TapZoneLayout.LeftRight, TapZoneLayout.EdgeOnly -> R.string.reader_settings_swap_tap_zones
                                    TapZoneLayout.RightHandedL, TapZoneLayout.LeftHandedL, TapZoneLayout.Custom ->
                                        R.string.reader_settings_swap_tap_zones_generic
                                }
                                SegmentedSwitchItem(
                                    title = stringResource(swapTitleRes),
                                    subtitle = stringResource(
                                        if (oneHandedMode) {
                                            R.string.reader_settings_swap_tap_zones_disabled_one_handed
                                        } else {
                                            R.string.reader_settings_swap_tap_zones_desc
                                        }
                                    ),
                                    checked = swapTapZones,
                                    enabled = !oneHandedMode,
                                    onCheckedChange = { onAction(ControlsAction.ToggleSwapTapZones(it)) }
                                )
                            }

                            item(key = "oneHandedMode") {
                                val oneHandedMode = rememberSetting(settingsProvider) { it.oneHandedMode }
                                SegmentedSwitchItem(
                                    title = stringResource(R.string.reader_settings_one_handed_mode),
                                    subtitle = stringResource(R.string.reader_settings_one_handed_mode_desc),
                                    checked = oneHandedMode,
                                    onCheckedChange = { onAction(ControlsAction.ToggleOneHandedMode(it)) }
                                )
                            }
                        }
                    }
                }
            }

            // --- 手势交互 ---
            section(
                keyPrefix = "gestures",
                titleRes = R.string.reader_settings_section_gestures
            ) {
                segmentedGroup(key = "items") {
                    item(key = "doubleTapAction") {
                        val doubleTapAction = rememberSetting(settingsProvider) { it.doubleTapAction }
                        SegmentedDropdownItem(
                            title = stringResource(R.string.reader_settings_double_tap_action),
                            selectedValue = doubleTapAction,
                            options = DoubleTapAction.entries,
                            onOptionSelected = { onAction(ControlsAction.SelectDoubleTapAction(it)) },
                            labelProvider = { action ->
                                when (action) {
                                    DoubleTapAction.None -> stringResource(R.string.reader_settings_double_tap_none)
                                    DoubleTapAction.ToggleBookmark -> stringResource(R.string.reader_settings_double_tap_bookmark)
                                    DoubleTapAction.ToggleAutoTurn -> stringResource(R.string.reader_settings_double_tap_auto_turn)
                                    DoubleTapAction.ToggleTheme -> stringResource(R.string.reader_settings_double_tap_theme)
                                }
                            }
                        )
                    }

                    item(key = "dampedPullSensitivity") {
                        val sensitivity = rememberSetting(settingsProvider) { it.dampedPullSensitivity }
                        SegmentedDropdownItem(
                            title = stringResource(R.string.reader_settings_damped_pull_sensitivity),
                            selectedValue = sensitivity,
                            options = DampedPullSensitivity.entries,
                            onOptionSelected = { onAction(ControlsAction.SelectDampedPullSensitivity(it)) },
                            labelProvider = { level ->
                                when (level) {
                                    DampedPullSensitivity.Low -> stringResource(R.string.reader_settings_damped_pull_low)
                                    DampedPullSensitivity.Medium -> stringResource(R.string.reader_settings_damped_pull_medium)
                                    DampedPullSensitivity.High -> stringResource(R.string.reader_settings_damped_pull_high)
                                }
                            }
                        )
                    }

                    item(key = "pullToSwitchBook") {
                        val pullToSwitchBook = rememberSetting(settingsProvider) { it.pullToSwitchBook }
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_pull_to_switch_book),
                            subtitle = stringResource(R.string.reader_settings_pull_to_switch_book_desc),
                            checked = pullToSwitchBook,
                            onCheckedChange = { onAction(ControlsAction.TogglePullToSwitchBook(it)) }
                        )
                    }
                }
            }

            // --- 硬件与反馈 ---
            section(
                keyPrefix = "hardware",
                titleRes = R.string.reader_settings_section_general_controls
            ) {
                segmentedGroup(key = "volume_keys") {
                    item(key = "volumeTurn") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_volume_turn),
                            subtitle = stringResource(R.string.reader_settings_volume_turn_desc),
                            checked = volumeKeyTurn,
                            onCheckedChange = { onAction(ControlsAction.ToggleVolumeKeyTurn(it)) }
                        )
                    }

                    expandableItem(key = "reverseVolumeKeys", visible = volumeKeyTurn) {
                        val reverseVolumeKeys = rememberSetting(settingsProvider) { it.reverseVolumeKeys }
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_reverse_volume_keys),
                            subtitle = stringResource(R.string.reader_settings_reverse_volume_keys_desc),
                            checked = reverseVolumeKeys,
                            onCheckedChange = { onAction(ControlsAction.ToggleReverseVolumeKeys(it)) }
                        )
                    }
                }

                segmentedGroup(key = "mouse_keyboard") {
                    item(key = "mouseWheelTurn") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_mouse_wheel_turn),
                            subtitle = stringResource(R.string.reader_settings_mouse_wheel_turn_desc),
                            checked = mouseWheelTurn,
                            onCheckedChange = { onAction(ControlsAction.ToggleMouseWheelTurn(it)) }
                        )
                    }

                    expandableItem(key = "reverseMouseWheel", visible = mouseWheelTurn) {
                        val reverseMouseWheel = rememberSetting(settingsProvider) { it.reverseMouseWheel }
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_reverse_mouse_wheel),
                            subtitle = stringResource(R.string.reader_settings_reverse_mouse_wheel_desc),
                            checked = reverseMouseWheel,
                            onCheckedChange = { onAction(ControlsAction.ToggleReverseMouseWheel(it)) }
                        )
                    }

                    item(key = "keyboardShortcuts") {
                        val customCount = rememberSetting(settingsProvider) { it.keyboardShortcutOverrides.size }
                        SegmentedNavigationItem(
                            title = stringResource(R.string.reader_settings_keyboard_shortcuts),
                            subtitle = if (customCount > 0) {
                                pluralStringResource(
                                    R.plurals.reader_settings_keyboard_shortcuts_customized,
                                    customCount,
                                    customCount
                                )
                            } else {
                                stringResource(R.string.reader_settings_keyboard_shortcuts_default)
                            },
                            icon = AperireIcons.Edit,
                            onClick = { showKeyboardShortcutsSheet = true }
                        )
                    }
                }

                segmentedGroup(key = "haptics") {
                    item(key = "haptic") {
                        val hapticFeedback = rememberSetting(settingsProvider) { it.hapticFeedback }
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_haptic),
                            subtitle = stringResource(R.string.reader_settings_haptic_desc),
                            checked = hapticFeedback,
                            onCheckedChange = { onAction(ControlsAction.ToggleHapticFeedback(it)) }
                        )
                    }

                    item(key = "boundaryHaptic") {
                        val boundaryHapticFeedback = rememberSetting(settingsProvider) { it.boundaryHapticFeedback }
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_boundary_haptic),
                            subtitle = stringResource(R.string.reader_settings_boundary_haptic_desc),
                            checked = boundaryHapticFeedback,
                            onCheckedChange = { onAction(ControlsAction.ToggleBoundaryHapticFeedback(it)) }
                        )
                    }
                }
            }

            // --- 显示 ---
            section(
                keyPrefix = "display",
                titleRes = R.string.reader_settings_section_display
            ) {
                segmentedGroup(key = "items") {
                    item(key = "keepScreenOn") {
                        val keepScreenOn = rememberSetting(settingsProvider) { it.keepScreenOn }
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_keep_screen_on),
                            subtitle = stringResource(R.string.reader_settings_keep_screen_on_desc),
                            checked = keepScreenOn,
                            onCheckedChange = { onAction(ControlsAction.ToggleKeepScreenOn(it)) }
                        )
                    }

                    item(key = "showSystemStatusBar") {
                        val showSystemStatusBar = rememberSetting(settingsProvider) { it.showSystemStatusBar }
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_show_system_status_bar),
                            subtitle = stringResource(R.string.reader_settings_show_system_status_bar_desc),
                            checked = showSystemStatusBar,
                            onCheckedChange = { onAction(ControlsAction.ToggleShowSystemStatusBar(it)) }
                        )
                    }
                }
            }
        }
    }

    if (showCustomGridEditor) {
        val initialSettings = remember { settingsProvider() }
        CustomTapGridEditorSheet(
            initialSettings = initialSettings,
            onSave = { x1, x2, y1, y2, actions ->
                onAction(ControlsAction.SaveCustomTapGrid(x1, x2, y1, y2, actions))
                showCustomGridEditor = false
            },
            onDismiss = { showCustomGridEditor = false }
        )
    }

    if (showKeyboardShortcutsSheet) {
        val currentSettings = settingsProvider()
        val effectiveRtl = isRtlReading ?: (currentSettings.writingMode == WritingMode.VerticalRtl)
        ReaderKeyboardShortcutsSheet(
            overrides = currentSettings.keyboardShortcutOverrides,
            isRtlProgression = effectiveRtl,
            onOverridesChange = { updated ->
                onAction(ControlsAction.UpdateKeyboardShortcutOverrides(updated))
            },
            onDismiss = { showKeyboardShortcutsSheet = false }
        )
    }
}

// endregion

// region 2. 翻页动画可视化选择器与屏幕热区卡片画廊

private val AnimationPreviewEasing = CubicBezierEasing(0.25f, 0.85f, 0.25f, 1.0f)

@Composable
private fun PageTurnAnimation.displayLabel(): String = when (this) {
    PageTurnAnimation.Curl -> stringResource(R.string.reader_settings_anim_curl)
    PageTurnAnimation.Cover -> stringResource(R.string.reader_settings_anim_cover)
    PageTurnAnimation.Slide -> stringResource(R.string.reader_settings_anim_slide)
    PageTurnAnimation.Fade -> stringResource(R.string.reader_settings_anim_fade)
    PageTurnAnimation.None -> stringResource(R.string.reader_settings_anim_none)
}

@Composable
private fun PageTurnAnimationSelectorItem(
    selectedAnimation: PageTurnAnimation,
    isRtl: Boolean,
    onSelectAnimation: (PageTurnAnimation) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fadeDuringSliderPeek()
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PageTurnAnimationOptions.forEach { anim ->
            PageTurnAnimationCard(
                animation = anim,
                isSelected = anim == selectedAnimation,
                isRtl = isRtl,
                onClick = { onSelectAnimation(anim) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PageTurnAnimationCard(
    animation: PageTurnAnimation,
    isSelected: Boolean,
    isRtl: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(12.dp)
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }
    val cardContainerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val labelColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val progress = if (isSelected) {
        val transition = rememberInfiniteTransition(label = "pageTurnPreview")
        val raw by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = AnimationPreviewEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "pageTurnPreviewProgress",
        )
        // 前 62% 执行单向翻页演示，后 38% 保持静置呼吸停顿，视觉克制不躁动。
        (raw / 0.62f).coerceIn(0f, 1f)
    } else {
        0.44f
    }

    Surface(
        shape = tileShape,
        color = cardContainerColor,
        border = BorderStroke(if (isSelected) 1.8.dp else 1.dp, borderColor),
        modifier = modifier
            .clip(tileShape)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
            }
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PageTurnPreviewCanvas(
                animation = animation,
                progress = progress,
                isSelected = isSelected,
                isRtl = isRtl,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(7.dp)),
            )

            Text(
                text = animation.displayLabel(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PageTurnPreviewCanvas(
    animation: PageTurnAnimation,
    progress: Float,
    isSelected: Boolean,
    isRtl: Boolean,
    modifier: Modifier = Modifier,
) {
    val pageBg = MaterialTheme.colorScheme.surface
    val nextPageBg = MaterialTheme.colorScheme.surfaceContainerLow
    val backPaperColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val lineColor = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    }
    val nextLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
    val frameStroke = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val t = progress.coerceIn(0f, 1f)

        withTransform({
            if (isRtl) {
                scale(scaleX = -1f, scaleY = 1f, pivot = center)
            }
        }) {
            drawRect(color = nextPageBg)

            when (animation) {
                PageTurnAnimation.Curl -> {
                    drawMiniPageLines(offsetX = 0f, width = w, height = h, lineColor = nextLineColor, alpha = 1f, variant = 1)
                    val curlX = w * (1f - t * 0.92f)
                    val curlWidth = (w * 0.26f * kotlin.math.sin(t * Math.PI).toFloat()).coerceAtLeast(0f)

                    clipRect(left = 0f, top = 0f, right = curlX, bottom = h) {
                        drawRect(color = pageBg)
                        drawMiniPageLines(offsetX = 0f, width = w, height = h, lineColor = lineColor, alpha = 1f, variant = 0)
                    }

                    if (curlWidth > 1f) {
                        val foldTopX = (curlX + curlWidth * 0.28f).coerceAtMost(w)
                        val foldBottomX = (curlX - curlWidth * 0.22f).coerceAtLeast(0f)
                        val backOuterX = (foldBottomX - curlWidth).coerceAtLeast(0f)

                        val shadowPath = Path().apply {
                            moveTo(foldTopX, 0f)
                            lineTo((foldTopX + curlWidth * 0.65f).coerceAtMost(w), 0f)
                            lineTo((foldBottomX + curlWidth * 0.75f).coerceAtMost(w), h)
                            lineTo(foldBottomX, h)
                            close()
                        }
                        drawPath(
                            path = shadowPath,
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.16f), Color.Transparent),
                                startX = foldBottomX,
                                endX = (foldTopX + curlWidth * 0.75f).coerceAtMost(w),
                            ),
                        )

                        val backPath = Path().apply {
                            moveTo(foldTopX, 0f)
                            lineTo(foldBottomX, h)
                            lineTo(backOuterX, h)
                            lineTo((foldTopX - curlWidth * 0.65f).coerceAtLeast(0f), 0f)
                            close()
                        }
                        drawPath(
                            path = backPath,
                            brush = Brush.horizontalGradient(
                                colors = listOf(backPaperColor.copy(alpha = 0.85f), pageBg, backPaperColor),
                                startX = backOuterX,
                                endX = foldTopX,
                            ),
                        )
                    }
                }

                PageTurnAnimation.Cover -> {
                    drawMiniPageLines(offsetX = 0f, width = w, height = h, lineColor = nextLineColor, alpha = 1f, variant = 1)
                    val shiftX = -w * t
                    val rightEdge = w + shiftX
                    if (rightEdge > 0f) {
                        drawRect(
                            color = Color.Black.copy(alpha = 0.08f * (1f - t)),
                            topLeft = Offset(rightEdge, 0f),
                            size = Size(w - rightEdge, h),
                        )
                        clipRect(left = 0f, top = 0f, right = rightEdge, bottom = h) {
                            drawRect(color = pageBg, topLeft = Offset(shiftX, 0f), size = Size(w, h))
                            drawMiniPageLines(offsetX = shiftX, width = w, height = h, lineColor = lineColor, alpha = 1f, variant = 0)
                        }
                        val shadowW = 8.dp.toPx()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.18f * (1f - t * 0.7f)), Color.Transparent),
                                startX = rightEdge,
                                endX = rightEdge + shadowW,
                            ),
                            topLeft = Offset(rightEdge, 0f),
                            size = Size(shadowW, h),
                        )
                    }
                }

                PageTurnAnimation.Slide -> {
                    val shiftX = -w * t
                    drawRect(color = pageBg, topLeft = Offset(shiftX, 0f), size = Size(w, h))
                    drawMiniPageLines(offsetX = shiftX, width = w, height = h, lineColor = lineColor, alpha = 1f, variant = 0)
                    drawRect(color = nextPageBg, topLeft = Offset(shiftX + w, 0f), size = Size(w, h))
                    drawMiniPageLines(offsetX = shiftX + w, width = w, height = h, lineColor = nextLineColor, alpha = 1f, variant = 1)
                    val seamX = shiftX + w
                    if (seamX in 0f..w) {
                        drawLine(
                            color = frameStroke,
                            start = Offset(seamX, 0f),
                            end = Offset(seamX, h),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                }

                PageTurnAnimation.Fade -> {
                    drawMiniPageLines(offsetX = 0f, width = w, height = h, lineColor = nextLineColor, alpha = 1f, variant = 1)
                    val topAlpha = (1f - t).coerceIn(0f, 1f)
                    if (topAlpha > 0.01f) {
                        drawRect(color = pageBg.copy(alpha = topAlpha))
                        drawMiniPageLines(offsetX = 0f, width = w, height = h, lineColor = lineColor, alpha = topAlpha, variant = 0)
                    }
                }

                PageTurnAnimation.None -> {
                    val showNext = t >= 0.5f
                    drawRect(color = if (showNext) nextPageBg else pageBg)
                    drawMiniPageLines(
                        offsetX = 0f,
                        width = w,
                        height = h,
                        lineColor = if (showNext) nextLineColor else lineColor,
                        alpha = 1f,
                        variant = if (showNext) 1 else 0,
                    )
                }
            }
        }

        drawRoundRect(
            color = frameStroke,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
            style = Stroke(width = 0.8.dp.toPx()),
        )
    }
}

private fun DrawScope.drawMiniPageLines(
    offsetX: Float,
    width: Float,
    height: Float,
    lineColor: Color,
    alpha: Float,
    variant: Int,
) {
    val padX = width * 0.16f
    val lineH = 2.4.dp.toPx()
    val radius = CornerRadius(lineH / 2f, lineH / 2f)
    val ratios = if (variant == 0) {
        floatArrayOf(0.56f, 0.86f, 0.78f, 0.64f)
    } else {
        floatArrayOf(0.72f, 0.62f, 0.88f, 0.50f)
    }
    val startY = height * 0.22f
    val stepY = height * 0.17f
    val maxLineW = (width - padX * 2f).coerceAtLeast(1f)
    val tint = lineColor.copy(alpha = lineColor.alpha * alpha)
    for (i in ratios.indices) {
        drawRoundRect(
            color = tint,
            topLeft = Offset(offsetX + padX, startY + i * stepY),
            size = Size(maxLineW * ratios[i], lineH),
            cornerRadius = radius,
        )
    }
}

private data class TapZonePreviewConfig(
    val tapZoneLayout: TapZoneLayout,
    val writingMode: WritingMode,
    val oneHandedMode: Boolean,
    val swapTapZones: Boolean,
    val customTapGridX1: Float,
    val customTapGridX2: Float,
    val customTapGridY1: Float,
    val customTapGridY2: Float,
    val customTapGridActions: List<ReaderTapAction>
)

private fun ReadingSettings.toTapZonePreviewConfig() = TapZonePreviewConfig(
    tapZoneLayout = tapZoneLayout,
    writingMode = writingMode,
    oneHandedMode = oneHandedMode,
    swapTapZones = swapTapZones,
    customTapGridX1 = customTapGridX1,
    customTapGridX2 = customTapGridX2,
    customTapGridY1 = customTapGridY1,
    customTapGridY2 = customTapGridY2,
    customTapGridActions = customTapGridActions
)

@Composable
private fun TapZoneLayout.displayLabel(): String = when (this) {
    TapZoneLayout.LeftRight -> stringResource(R.string.reader_settings_tap_zone_left_right)
    TapZoneLayout.UpDown -> stringResource(R.string.reader_settings_tap_zone_up_down)
    TapZoneLayout.EdgeOnly -> stringResource(R.string.reader_settings_tap_zone_edge)
    TapZoneLayout.RightHandedL -> stringResource(R.string.reader_settings_tap_zone_right_l)
    TapZoneLayout.LeftHandedL -> stringResource(R.string.reader_settings_tap_zone_left_l)
    TapZoneLayout.Custom -> stringResource(R.string.reader_settings_tap_zone_custom)
}

@Composable
private fun TapZoneCardGallery(
    config: TapZonePreviewConfig,
    isRtl: Boolean,
    onSelectLayout: (TapZoneLayout) -> Unit,
    onOpenCustomGridEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier
            .fadeDuringSliderPeek()
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = TapZoneLayout.entries,
            key = { it.name },
        ) { layout ->
            TapZoneCard(
                layout = layout,
                config = config,
                isRtl = isRtl,
                isSelected = config.tapZoneLayout == layout,
                onClick = {
                    if (config.tapZoneLayout == layout && layout == TapZoneLayout.Custom) {
                        onOpenCustomGridEditor()
                    } else {
                        onSelectLayout(layout)
                    }
                },
            )
        }
    }
}

@Composable
private fun TapZoneCard(
    layout: TapZoneLayout,
    config: TapZonePreviewConfig,
    isRtl: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(12.dp)
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }
    val cardContainerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val labelColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = tileShape,
        color = cardContainerColor,
        border = BorderStroke(if (isSelected) 1.8.dp else 1.dp, borderColor),
        modifier = modifier
            .width(96.dp)
            .clip(tileShape)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
            }
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TapZonePreviewCanvas(
                layout = layout,
                config = config,
                isRtl = isRtl,
                isSelected = isSelected,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(7.dp)),
            )

            Text(
                text = layout.displayLabel(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private data class TapZoneCanvasPalette(
    val pageBg: Color,
    val pageLine: Color,
    val nextFill: Color,
    val nextGlyph: Color,
    val prevFill: Color,
    val prevGlyph: Color,
    val menuGlyph: Color,
    val noneFill: Color,
    val noneGlyph: Color,
    val extraFill: Color,
    val extraGlyph: Color,
    val dividerStroke: Color,
    val frameStroke: Color,
)

@Composable
private fun TapZonePreviewCanvas(
    layout: TapZoneLayout,
    config: TapZonePreviewConfig,
    isRtl: Boolean,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val palette = if (isSelected) {
        TapZoneCanvasPalette(
            pageBg = colors.surface,
            pageLine = colors.onSurfaceVariant.copy(alpha = 0.11f),
            nextFill = colors.primary.copy(alpha = 0.25f),
            nextGlyph = colors.primary.copy(alpha = 0.95f),
            prevFill = colors.tertiary.copy(alpha = 0.14f),
            prevGlyph = colors.tertiary.copy(alpha = 0.88f),
            menuGlyph = colors.onSurfaceVariant.copy(alpha = 0.56f),
            noneFill = colors.surfaceContainerLow.copy(alpha = 0.72f),
            noneGlyph = colors.outline.copy(alpha = 0.42f),
            extraFill = colors.secondary.copy(alpha = 0.20f),
            extraGlyph = colors.secondary.copy(alpha = 0.90f),
            dividerStroke = colors.primary.copy(alpha = 0.28f),
            frameStroke = colors.outlineVariant.copy(alpha = 0.45f),
        )
    } else {
        TapZoneCanvasPalette(
            pageBg = colors.surface,
            pageLine = colors.onSurfaceVariant.copy(alpha = 0.09f),
            nextFill = colors.onSurfaceVariant.copy(alpha = 0.13f),
            nextGlyph = colors.onSurfaceVariant.copy(alpha = 0.50f),
            prevFill = colors.onSurfaceVariant.copy(alpha = 0.06f),
            prevGlyph = colors.onSurfaceVariant.copy(alpha = 0.36f),
            menuGlyph = colors.onSurfaceVariant.copy(alpha = 0.38f),
            noneFill = colors.surfaceContainerLow.copy(alpha = 0.55f),
            noneGlyph = colors.outline.copy(alpha = 0.28f),
            extraFill = colors.onSurfaceVariant.copy(alpha = 0.10f),
            extraGlyph = colors.onSurfaceVariant.copy(alpha = 0.44f),
            dividerStroke = colors.outlineVariant.copy(alpha = 0.45f),
            frameStroke = colors.outlineVariant.copy(alpha = 0.45f),
        )
    }

    val baseLeft = if (isRtl) ReaderTapAction.NextPage else ReaderTapAction.PrevPage
    val baseRight = if (isRtl) ReaderTapAction.PrevPage else ReaderTapAction.NextPage
    val leftAction = resolveEffectiveAction(baseLeft, config.oneHandedMode, config.swapTapZones)
    val rightAction = resolveEffectiveAction(baseRight, config.oneHandedMode, config.swapTapZones)
    val prevAction = resolveEffectiveAction(ReaderTapAction.PrevPage, config.oneHandedMode, config.swapTapZones)
    val nextAction = resolveEffectiveAction(ReaderTapAction.NextPage, config.oneHandedMode, config.swapTapZones)
    val menuAction = ReaderTapAction.ToggleControls

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val dash = PathEffect.dashPathEffect(floatArrayOf(2.8.dp.toPx(), 2.2.dp.toPx()))
        val dividerW = 0.8.dp.toPx()

        drawRect(color = palette.pageBg)
        drawMiniPageLines(
            offsetX = 0f,
            width = w,
            height = h,
            lineColor = palette.pageLine,
            alpha = 1f,
            variant = 0,
        )

        when (layout) {
            TapZoneLayout.LeftRight -> {
                val x1 = w * 0.30f
                val x2 = w * 0.70f
                drawTapZoneRect(0f, 0f, x1, h, leftAction, palette, isRtl = isRtl)
                drawTapZoneRect(x1, 0f, x2, h, menuAction, palette, isRtl = isRtl)
                drawTapZoneRect(x2, 0f, w, h, rightAction, palette, isRtl = isRtl)
                drawLine(palette.dividerStroke, Offset(x1, 0f), Offset(x1, h), dividerW, pathEffect = dash)
                drawLine(palette.dividerStroke, Offset(x2, 0f), Offset(x2, h), dividerW, pathEffect = dash)
            }

            TapZoneLayout.UpDown -> {
                val y1 = h * 0.30f
                val y2 = h * 0.70f
                drawTapZoneRect(0f, 0f, w, y1, prevAction, palette, isVerticalAxis = true)
                drawTapZoneRect(0f, y1, w, y2, menuAction, palette, isVerticalAxis = true)
                drawTapZoneRect(0f, y2, w, h, nextAction, palette, isVerticalAxis = true)
                drawLine(palette.dividerStroke, Offset(0f, y1), Offset(w, y1), dividerW, pathEffect = dash)
                drawLine(palette.dividerStroke, Offset(0f, y2), Offset(w, y2), dividerW, pathEffect = dash)
            }

            TapZoneLayout.EdgeOnly -> {
                val x1 = w * 0.16f
                val x2 = w * 0.84f
                drawTapZoneRect(0f, 0f, x1, h, leftAction, palette, isRtl = isRtl)
                drawTapZoneRect(x1, 0f, x2, h, menuAction, palette, isRtl = isRtl)
                drawTapZoneRect(x2, 0f, w, h, rightAction, palette, isRtl = isRtl)
                drawLine(palette.dividerStroke, Offset(x1, 0f), Offset(x1, h), dividerW, pathEffect = dash)
                drawLine(palette.dividerStroke, Offset(x2, 0f), Offset(x2, h), dividerW, pathEffect = dash)
            }

            TapZoneLayout.RightHandedL -> drawLShapeTapZones(
                isRightHanded = true,
                prevAction = prevAction,
                nextAction = nextAction,
                menuAction = menuAction,
                palette = palette,
                isRtl = isRtl,
                dividerWidth = dividerW,
                dash = dash,
            )

            TapZoneLayout.LeftHandedL -> drawLShapeTapZones(
                isRightHanded = false,
                prevAction = prevAction,
                nextAction = nextAction,
                menuAction = menuAction,
                palette = palette,
                isRtl = isRtl,
                dividerWidth = dividerW,
                dash = dash,
            )

            TapZoneLayout.Custom -> {
                val xs = floatArrayOf(0f, w * config.customTapGridX1, w * config.customTapGridX2, w)
                val ys = floatArrayOf(0f, h * config.customTapGridY1, h * config.customTapGridY2, h)
                for (row in 0..2) {
                    for (col in 0..2) {
                        val rawAction = config.customTapGridActions.getOrElse(row * 3 + col) { ReaderTapAction.ToggleControls }
                        val effective = resolveEffectiveAction(rawAction, config.oneHandedMode, config.swapTapZones)
                        drawTapZoneRect(
                            left = xs[col],
                            top = ys[row],
                            right = xs[col + 1],
                            bottom = ys[row + 1],
                            action = effective,
                            palette = palette,
                            isRtl = isRtl,
                            compactGlyph = true,
                        )
                    }
                }
                for (i in 1..2) {
                    drawLine(palette.dividerStroke, Offset(xs[i], 0f), Offset(xs[i], h), dividerW, pathEffect = dash)
                    drawLine(palette.dividerStroke, Offset(0f, ys[i]), Offset(w, ys[i]), dividerW, pathEffect = dash)
                }
            }
        }

        drawRoundRect(
            color = palette.frameStroke,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
            style = Stroke(width = 0.8.dp.toPx()),
        )
    }
}

private fun DrawScope.drawLShapeTapZones(
    isRightHanded: Boolean,
    prevAction: ReaderTapAction,
    nextAction: ReaderTapAction,
    menuAction: ReaderTapAction,
    palette: TapZoneCanvasPalette,
    isRtl: Boolean,
    dividerWidth: Float,
    dash: PathEffect,
) {
    val w = size.width
    val h = size.height
    val x1 = w / 3f
    val x2 = w * 2f / 3f
    val y1 = h / 3f
    val y2 = h * 2f / 3f

    val nextPath = Path().apply {
        if (isRightHanded) {
            moveTo(x2, 0f)
            lineTo(w, 0f)
            lineTo(w, h)
            lineTo(0f, h)
            lineTo(0f, y2)
            lineTo(x2, y2)
            close()
        } else {
            moveTo(0f, 0f)
            lineTo(x1, 0f)
            lineTo(x1, y2)
            lineTo(w, y2)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
    }

    val prevPath = Path().apply {
        if (isRightHanded) {
            moveTo(0f, 0f)
            lineTo(x2, 0f)
            lineTo(x2, y1)
            lineTo(x1, y1)
            lineTo(x1, y2)
            lineTo(0f, y2)
            close()
        } else {
            moveTo(x1, 0f)
            lineTo(w, 0f)
            lineTo(w, y2)
            lineTo(x2, y2)
            lineTo(x2, y1)
            lineTo(x1, y1)
            close()
        }
    }

    val nextFill = palette.fillFor(nextAction)
    if (nextFill != Color.Transparent) {
        drawPath(path = nextPath, color = nextFill)
    }
    val prevFill = palette.fillFor(prevAction)
    if (prevFill != Color.Transparent) {
        drawPath(path = prevPath, color = prevFill)
    }

    val boundaryPath = Path().apply {
        if (isRightHanded) {
            moveTo(x2, 0f)
            lineTo(x2, y2)
            lineTo(0f, y2)
            moveTo(x1, y2)
            lineTo(x1, y1)
            lineTo(x2, y1)
        } else {
            moveTo(x1, 0f)
            lineTo(x1, y2)
            lineTo(w, y2)
            moveTo(x2, y2)
            lineTo(x2, y1)
            lineTo(x1, y1)
        }
    }
    drawPath(
        path = boundaryPath,
        color = palette.dividerStroke,
        style = Stroke(width = dividerWidth, pathEffect = dash),
    )

    val prevCenterX = if (isRightHanded) x1 else x2
    drawTapZoneGlyph(
        center = Offset(prevCenterX, y1 * 0.5f),
        maxDim = minOf(x1, y1),
        action = prevAction,
        palette = palette,
        isRtl = isRtl,
    )
    drawTapZoneGlyph(
        center = Offset(w * 0.5f, h * 0.5f),
        maxDim = minOf(x1, y1),
        action = menuAction,
        palette = palette,
        isRtl = isRtl,
    )
    drawTapZoneGlyph(
        center = Offset(w * 0.5f, (y2 + h) * 0.5f),
        maxDim = minOf(x1, y1),
        action = nextAction,
        palette = palette,
        isRtl = isRtl,
    )
}

private fun DrawScope.drawTapZoneRect(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    action: ReaderTapAction,
    palette: TapZoneCanvasPalette,
    isVerticalAxis: Boolean = false,
    isRtl: Boolean = false,
    compactGlyph: Boolean = false,
) {
    val rectW = (right - left).coerceAtLeast(0f)
    val rectH = (bottom - top).coerceAtLeast(0f)
    val fill = palette.fillFor(action)
    if (fill != Color.Transparent && rectW > 0f && rectH > 0f) {
        drawRect(
            color = fill,
            topLeft = Offset(left, top),
            size = Size(rectW, rectH),
        )
    }
    drawTapZoneGlyph(
        center = Offset((left + right) * 0.5f, (top + bottom) * 0.5f),
        maxDim = minOf(rectW, rectH),
        action = action,
        palette = palette,
        isVerticalAxis = isVerticalAxis,
        isRtl = isRtl,
        compact = compactGlyph,
    )
}

private fun TapZoneCanvasPalette.fillFor(action: ReaderTapAction): Color = when (action) {
    ReaderTapAction.NextPage -> nextFill
    ReaderTapAction.PrevPage -> prevFill
    ReaderTapAction.ToggleControls -> Color.Transparent
    ReaderTapAction.None -> noneFill
    ReaderTapAction.ToggleBookmark,
    ReaderTapAction.ToggleTheme,
    ReaderTapAction.ToggleTts,
    ReaderTapAction.ToggleAutoTurn -> extraFill
}

private fun DrawScope.drawTapZoneGlyph(
    center: Offset,
    maxDim: Float,
    action: ReaderTapAction,
    palette: TapZoneCanvasPalette,
    isVerticalAxis: Boolean = false,
    isRtl: Boolean = false,
    compact: Boolean = false,
) {
    val minDrawablePx = 10.dp.toPx()
    if (maxDim < minDrawablePx) return

    val strokeWidth = if (compact) 1.25.dp.toPx() else 1.5.dp.toPx()
    val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val maxRadius = if (compact) 3.2.dp.toPx() else 4.2.dp.toPx()
    val r = (maxDim * 0.24f).coerceAtMost(maxRadius)

    when (action) {
        ReaderTapAction.NextPage,
        ReaderTapAction.PrevPage -> {
            val isForward = action == ReaderTapAction.NextPage
            val tint = if (isForward) palette.nextGlyph else palette.prevGlyph
            val path = Path().apply {
                when {
                    isVerticalAxis && isForward -> {
                        moveTo(center.x - r, center.y - r * 0.45f)
                        lineTo(center.x, center.y + r * 0.55f)
                        lineTo(center.x + r, center.y - r * 0.45f)
                    }
                    isVerticalAxis -> {
                        moveTo(center.x - r, center.y + r * 0.45f)
                        lineTo(center.x, center.y - r * 0.55f)
                        lineTo(center.x + r, center.y + r * 0.45f)
                    }
                    isForward xor isRtl -> {
                        moveTo(center.x - r * 0.45f, center.y - r)
                        lineTo(center.x + r * 0.55f, center.y)
                        lineTo(center.x - r * 0.45f, center.y + r)
                    }
                    else -> {
                        moveTo(center.x + r * 0.45f, center.y - r)
                        lineTo(center.x - r * 0.55f, center.y)
                        lineTo(center.x + r * 0.45f, center.y + r)
                    }
                }
            }
            drawPath(path = path, color = tint, style = stroke)
        }

        ReaderTapAction.ToggleControls -> {
            drawCircle(
                color = palette.pageBg.copy(alpha = 0.92f),
                radius = r * 1.65f,
                center = center,
            )
            val halfW = r * 0.95f
            val dy = r * 0.68f
            for (row in -1..1) {
                val y = center.y + row * dy
                drawLine(
                    color = palette.menuGlyph,
                    start = Offset(center.x - halfW, y),
                    end = Offset(center.x + halfW, y),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )
            }
        }

        ReaderTapAction.None -> {
            drawLine(
                color = palette.noneGlyph,
                start = Offset(center.x - r * 0.7f, center.y),
                end = Offset(center.x + r * 0.7f, center.y),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }

        ReaderTapAction.ToggleBookmark,
        ReaderTapAction.ToggleTheme,
        ReaderTapAction.ToggleTts,
        ReaderTapAction.ToggleAutoTurn -> {
            val diamond = Path().apply {
                moveTo(center.x, center.y - r * 0.8f)
                lineTo(center.x + r * 0.8f, center.y)
                lineTo(center.x, center.y + r * 0.8f)
                lineTo(center.x - r * 0.8f, center.y)
                close()
            }
            drawPath(path = diamond, color = palette.extraGlyph)
        }
    }
}

private enum class GridDragAxis {
    Columns,
    Rows,
}

@Composable
private fun CustomTapGridCells(
    x1: Float,
    x2: Float,
    y1: Float,
    y2: Float,
    actions: List<ReaderTapAction>,
    selectedIndices: Set<Int>,
    onCellClick: (Int) -> Unit,
    onCellLongClick: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        for (row in 0..2) {
            val rowWeight = when (row) {
                0 -> y1
                1 -> y2 - y1
                else -> 1f - y2
            }.coerceAtLeast(ControlsDefaults.GridMinCellWeight)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(rowWeight),
            ) {
                for (col in 0..2) {
                    val colWeight = when (col) {
                        0 -> x1
                        1 -> x2 - x1
                        else -> 1f - x2
                    }.coerceAtLeast(ControlsDefaults.GridMinCellWeight)

                    val index = row * 3 + col
                    val displayAction = actions.getOrElse(index) { ReaderTapAction.ToggleControls }

                    TapZoneCell(
                        action = displayAction,
                        label = displayAction.displayLabel(),
                        icon = displayAction.displayIcon(),
                        isSelected = index in selectedIndices,
                        onClick = { onCellClick(index) },
                        onLongClick = { onCellLongClick(index) },
                        modifier = Modifier.weight(colWeight),
                    )
                }
            }
        }
    }
}

@Composable
private fun GridSelectionOverlay(
    x1: Float,
    x2: Float,
    y1: Float,
    y2: Float,
    selectedIndices: Set<Int>,
    modifier: Modifier = Modifier,
) {
    if (selectedIndices.isEmpty()) return

    val borderColor = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier.fillMaxSize()) {
        val strokeW = 2.dp.toPx()
        val inset = strokeW / 2f
        val innerCorner = (16.dp.toPx() - inset).coerceAtLeast(0f)
        val xs = floatArrayOf(0f, size.width * x1, size.width * x2, size.width)
        val ys = floatArrayOf(0f, size.height * y1, size.height * y2, size.height)

        var mergedPath: Path? = null
        for (index in selectedIndices) {
            val cellPath = buildSelectionCellPath(
                index = index,
                selectedIndices = selectedIndices,
                xs = xs,
                ys = ys,
                inset = inset,
                innerCorner = innerCorner,
            )
            mergedPath = if (mergedPath == null) {
                cellPath
            } else {
                Path.combine(PathOperation.Union, mergedPath, cellPath)
            }
        }

        mergedPath?.let { path ->
            drawPath(
                path = path,
                color = borderColor,
                style = Stroke(width = strokeW, join = StrokeJoin.Round),
            )
        }
    }
}

private fun buildSelectionCellPath(
    index: Int,
    selectedIndices: Set<Int>,
    xs: FloatArray,
    ys: FloatArray,
    inset: Float,
    innerCorner: Float,
): Path {
    val row = index / 3
    val col = index % 3
    val overlapPx = 0.5f
    val hasRightNeighbor = col < 2 && (row * 3 + col + 1) in selectedIndices
    val hasBottomNeighbor = row < 2 && ((row + 1) * 3 + col) in selectedIndices

    val left = if (col == 0) inset else xs[col]
    val right = if (col == 2) xs[3] - inset else xs[col + 1] + if (hasRightNeighbor) overlapPx else 0f
    val top = if (row == 0) inset else ys[row]
    val bottom = if (row == 2) ys[3] - inset else ys[row + 1] + if (hasBottomNeighbor) overlapPx else 0f

    val corner = CornerRadius(innerCorner)
    return Path().apply {
        addRoundRect(
            RoundRect(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                topLeftCornerRadius = if (row == 0 && col == 0) corner else CornerRadius.Zero,
                topRightCornerRadius = if (row == 0 && col == 2) corner else CornerRadius.Zero,
                bottomLeftCornerRadius = if (row == 2 && col == 0) corner else CornerRadius.Zero,
                bottomRightCornerRadius = if (row == 2 && col == 2) corner else CornerRadius.Zero,
            )
        )
    }
}

@Composable
private fun CustomTapGridEditorSheet(
    initialSettings: ReadingSettings,
    onSave: (x1: Float, x2: Float, y1: Float, y2: Float, actions: List<ReaderTapAction>) -> Unit,
    onDismiss: () -> Unit,
) {
    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
    ) {
        CustomTapGridEditorContent(
            initialSettings = initialSettings,
            onSave = onSave,
        )
    }
}

@Composable
internal fun CustomTapGridEditorContent(
    initialSettings: ReadingSettings,
    onSave: (x1: Float, x2: Float, y1: Float, y2: Float, actions: List<ReaderTapAction>) -> Unit,
    modifier: Modifier = Modifier,
    initialSelectedIndices: Set<Int> = setOf(ControlsDefaults.GridCenterCellIndex),
    initialMultiSelect: Boolean = false,
) {
    var x1 by remember { mutableFloatStateOf(initialSettings.customTapGridX1) }
    var x2 by remember { mutableFloatStateOf(initialSettings.customTapGridX2) }
    var y1 by remember { mutableFloatStateOf(initialSettings.customTapGridY1) }
    var y2 by remember { mutableFloatStateOf(initialSettings.customTapGridY2) }
    var actions by remember { mutableStateOf(initialSettings.customTapGridActions) }
    var selectedIndices by remember {
        mutableStateOf(
            initialSelectedIndices.ifEmpty { setOf(ControlsDefaults.GridCenterCellIndex) }
        )
    }
    var primarySelectedIndex by remember {
        mutableIntStateOf(
            initialSelectedIndices.firstOrNull() ?: ControlsDefaults.GridCenterCellIndex
        )
    }
    var isMultiSelectMode by remember { mutableStateOf(initialMultiSelect || initialSelectedIndices.size > 1) }
    var activeDragAxis by remember { mutableStateOf<GridDragAxis?>(null) }

    val haptics = AperireHaptics.current
    val isModified = isCustomGridModified(x1, x2, y1, y2, actions)
    val onCellTap: (Int) -> Unit = { index ->
        val (nextSelection, nextPrimary) = toggleGridCellSelection(
            index = index,
            selectedIndices = selectedIndices,
            primarySelectedIndex = primarySelectedIndex,
            isMultiSelectMode = isMultiSelectMode,
        )
        selectedIndices = nextSelection
        primarySelectedIndex = nextPrimary
        haptics.click()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
    ) {
        GridEditorHeaderRow(
            isResetEnabled = isModified,
            onReset = {
                x1 = ReadingSettings.DEFAULT.customTapGridX1
                x2 = ReadingSettings.DEFAULT.customTapGridX2
                y1 = ReadingSettings.DEFAULT.customTapGridY1
                y2 = ReadingSettings.DEFAULT.customTapGridY2
                actions = DEFAULT_CUSTOM_TAP_GRID_ACTIONS
                selectedIndices = setOf(ControlsDefaults.GridCenterCellIndex)
                primarySelectedIndex = ControlsDefaults.GridCenterCellIndex
                isMultiSelectMode = false
            },
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GridRatioReadoutRow(
                x1 = x1,
                x2 = x2,
                y1 = y1,
                y2 = y2,
                activeDragAxis = activeDragAxis,
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier
                    .widthIn(max = 224.dp)
                    .fillMaxWidth()
                    .aspectRatio(0.78f),
            ) {
                val pageLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.08f)
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val widthPx = constraints.maxWidth.toFloat()
                    val heightPx = constraints.maxHeight.toFloat()

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawMiniPageLines(
                            offsetX = 0f,
                            width = size.width,
                            height = size.height,
                            lineColor = pageLineColor,
                            alpha = 1f,
                            variant = 0,
                        )
                    }

                    CustomTapGridCells(
                        x1 = x1,
                        x2 = x2,
                        y1 = y1,
                        y2 = y2,
                        actions = actions,
                        selectedIndices = selectedIndices,
                        onCellClick = onCellTap,
                        onCellLongClick = { index ->
                            isMultiSelectMode = true
                            selectedIndices = selectedIndices + index
                            primarySelectedIndex = index
                            haptics.longPress()
                        },
                    )

                    GridSelectionOverlay(
                        x1 = x1,
                        x2 = x2,
                        y1 = y1,
                        y2 = y2,
                        selectedIndices = selectedIndices,
                    )

                    val applySnappedBound: (Float, Float, Float, Float, (Float) -> Unit) -> Unit =
                        { current, rawNext, minBound, maxBound, apply ->
                            val snapped = snapGridBound(rawNext, minBound, maxBound)
                            if (abs(snapped - current) > 0.0005f) {
                                val crossedSnapPoint = ControlsDefaults.GridSnapPoints.any { point ->
                                    abs(snapped - point) < 0.001f && abs(current - point) >= 0.001f
                                }
                                apply(snapped)
                                if (crossedSnapPoint) {
                                    haptics.threshold()
                                }
                            }
                        }

                    GridDividerHandle(
                        isVertical = true,
                        fraction = x1,
                        dimensionPx = widthPx,
                        onDragStateChange = { dragging ->
                            activeDragAxis = if (dragging) GridDragAxis.Columns else null
                        },
                        onDragToFraction = { rawNext ->
                            val maxBound = (x2 - ControlsDefaults.GridMinGap).coerceAtLeast(ControlsDefaults.GridMinBound)
                            applySnappedBound(x1, rawNext, ControlsDefaults.GridMinBound, maxBound) { x1 = it }
                        },
                    )

                    GridDividerHandle(
                        isVertical = true,
                        fraction = x2,
                        dimensionPx = widthPx,
                        onDragStateChange = { dragging ->
                            activeDragAxis = if (dragging) GridDragAxis.Columns else null
                        },
                        onDragToFraction = { rawNext ->
                            val minBound = (x1 + ControlsDefaults.GridMinGap).coerceAtMost(ControlsDefaults.GridMaxBound)
                            applySnappedBound(x2, rawNext, minBound, ControlsDefaults.GridMaxBound) { x2 = it }
                        },
                    )

                    GridDividerHandle(
                        isVertical = false,
                        fraction = y1,
                        dimensionPx = heightPx,
                        onDragStateChange = { dragging ->
                            activeDragAxis = if (dragging) GridDragAxis.Rows else null
                        },
                        onDragToFraction = { rawNext ->
                            val maxBound = (y2 - ControlsDefaults.GridMinGap).coerceAtLeast(ControlsDefaults.GridMinBound)
                            applySnappedBound(y1, rawNext, ControlsDefaults.GridMinBound, maxBound) { y1 = it }
                        },
                    )

                    GridDividerHandle(
                        isVertical = false,
                        fraction = y2,
                        dimensionPx = heightPx,
                        onDragStateChange = { dragging ->
                            activeDragAxis = if (dragging) GridDragAxis.Rows else null
                        },
                        onDragToFraction = { rawNext ->
                            val minBound = (y1 + ControlsDefaults.GridMinGap).coerceAtMost(ControlsDefaults.GridMaxBound)
                            applySnappedBound(y2, rawNext, minBound, ControlsDefaults.GridMaxBound) { y2 = it }
                        },
                    )
                }
            }

            val uniformSelectedAction = selectedIndices
                .map { actions.getOrElse(it) { ReaderTapAction.ToggleControls } }
                .distinct()
                .singleOrNull()
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GridSelectionActionHeader(
                    selectedIndices = selectedIndices,
                    uniformAction = uniformSelectedAction,
                    isMultiSelectMode = isMultiSelectMode,
                    onEnterMultiSelect = {
                        isMultiSelectMode = true
                        haptics.click()
                    },
                    onSelectAll = {
                        selectedIndices = (0..8).toSet()
                        haptics.click()
                    },
                    onExitMultiSelect = {
                        isMultiSelectMode = false
                        val anchor = primarySelectedIndex.takeIf { it in selectedIndices } ?: selectedIndices.first()
                        selectedIndices = setOf(anchor)
                        primarySelectedIndex = anchor
                    },
                )

                GridActionTileMatrix(
                    uniformSelectedAction = uniformSelectedAction,
                    onSelectAction = { option ->
                        actions = actions.toMutableList().also { list ->
                            selectedIndices.forEach { index ->
                                if (index in list.indices) {
                                    list[index] = option
                                }
                            }
                        }
                        haptics.click()
                    },
                )
            }

            if (initialSettings.oneHandedMode || initialSettings.swapTapZones) {
                GridOverrideHintBanner()
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Button(
            onClick = { onSave(x1, x2, y1, y2, actions) },
            shape = PillShape,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.reader_settings_tap_zone_save),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private fun isCustomGridModified(
    x1: Float,
    x2: Float,
    y1: Float,
    y2: Float,
    actions: List<ReaderTapAction>,
): Boolean = abs(x1 - ReadingSettings.DEFAULT.customTapGridX1) > ControlsDefaults.GridModifiedEpsilon ||
    abs(x2 - ReadingSettings.DEFAULT.customTapGridX2) > ControlsDefaults.GridModifiedEpsilon ||
    abs(y1 - ReadingSettings.DEFAULT.customTapGridY1) > ControlsDefaults.GridModifiedEpsilon ||
    abs(y2 - ReadingSettings.DEFAULT.customTapGridY2) > ControlsDefaults.GridModifiedEpsilon ||
    actions != DEFAULT_CUSTOM_TAP_GRID_ACTIONS

private fun toggleGridCellSelection(
    index: Int,
    selectedIndices: Set<Int>,
    primarySelectedIndex: Int,
    isMultiSelectMode: Boolean,
): Pair<Set<Int>, Int> {
    if (!isMultiSelectMode) return setOf(index) to index
    if (index !in selectedIndices) return (selectedIndices + index) to index
    if (selectedIndices.size <= 1) return selectedIndices to primarySelectedIndex
    val next = selectedIndices - index
    val nextPrimary = if (primarySelectedIndex == index) next.last() else primarySelectedIndex
    return next to nextPrimary
}

@Composable
private fun GridEditorHeaderRow(
    isResetEnabled: Boolean,
    onReset: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.reader_settings_tap_zone_custom),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.reader_settings_tap_zone_edit_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        TextButton(
            onClick = onReset,
            enabled = isResetEnabled,
            shape = PillShape,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = AperireIcons.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.reader_settings_tap_zone_reset_grid),
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun GridSelectionActionHeader(
    selectedIndices: Set<Int>,
    uniformAction: ReaderTapAction?,
    isMultiSelectMode: Boolean,
    onEnterMultiSelect: () -> Unit,
    onSelectAll: () -> Unit,
    onExitMultiSelect: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        uniformAction?.let { tapActionAccentColor(it) }
                            ?: MaterialTheme.colorScheme.primary
                    )
            )
            Text(
                text = if (selectedIndices.size == 1) {
                    gridCellPositionLabel(selectedIndices.first())
                } else {
                    pluralStringResource(
                        R.plurals.reader_settings_tap_zone_selected_count,
                        selectedIndices.size,
                        selectedIndices.size,
                    )
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = "·",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.outline,
            )
            Text(
                text = uniformAction?.displayLabel()
                    ?: stringResource(R.string.reader_settings_tap_zone_mixed_actions),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isMultiSelectMode) {
                if (selectedIndices.size < 9) {
                    SelectionHeaderPillButton(
                        text = stringResource(R.string.reader_settings_tap_zone_select_all),
                        highlighted = false,
                        onClick = onSelectAll,
                    )
                }
                SelectionHeaderPillButton(
                    text = stringResource(R.string.reader_settings_tap_zone_multi_select_done),
                    highlighted = true,
                    onClick = onExitMultiSelect,
                )
            } else {
                SelectionHeaderPillButton(
                    text = stringResource(R.string.reader_settings_tap_zone_multi_select),
                    highlighted = false,
                    onClick = onEnterMultiSelect,
                )
            }
        }
    }
}

@Composable
private fun GridActionTileMatrix(
    uniformSelectedAction: ReaderTapAction?,
    onSelectAction: (ReaderTapAction) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CustomTapActionRows.forEach { rowOptions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowOptions.forEach { option ->
                    CustomTapActionTile(
                        action = option,
                        isSelected = option == uniformSelectedAction,
                        onClick = { onSelectAction(option) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun GridOverrideHintBanner() {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = AperireIcons.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = stringResource(R.string.reader_settings_tap_zone_custom_override_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SelectionHeaderPillButton(
    text: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = PillShape,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier
            .clip(PillShape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            color = if (highlighted) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun GridRatioReadoutRow(
    x1: Float,
    x2: Float,
    y1: Float,
    y2: Float,
    activeDragAxis: GridDragAxis?,
) {
    val (c1, c2, c3) = formatSplitPercentages(x1, x2)
    val (r1, r2, r3) = formatSplitPercentages(y1, y2)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GridRatioPill(
            text = stringResource(R.string.reader_settings_tap_zone_grid_columns_ratio, c1, c2, c3),
            highlighted = activeDragAxis == GridDragAxis.Columns,
        )
        GridRatioPill(
            text = stringResource(R.string.reader_settings_tap_zone_grid_rows_ratio, r1, r2, r3),
            highlighted = activeDragAxis == GridDragAxis.Rows,
        )
    }
}

@Composable
private fun GridRatioPill(
    text: String,
    highlighted: Boolean,
) {
    Surface(
        shape = PillShape,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
        },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            color = if (highlighted) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun CustomTapActionTile(
    action: ReaderTapAction,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(12.dp)
    val accent = tapActionAccentColor(action)
    val containerColor = if (isSelected) {
        when (action) {
            ReaderTapAction.NextPage -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            ReaderTapAction.PrevPage -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
            ReaderTapAction.ToggleControls -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            ReaderTapAction.None -> MaterialTheme.colorScheme.surfaceContainerHighest
            ReaderTapAction.ToggleBookmark,
            ReaderTapAction.ToggleTheme,
            ReaderTapAction.ToggleTts,
            ReaderTapAction.ToggleAutoTurn -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        }
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val borderColor = if (isSelected) {
        accent
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }
    val contentColor = if (isSelected) {
        accent
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = tileShape,
        color = containerColor,
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .height(54.dp)
            .clip(tileShape)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
            }
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            Icon(
                imageVector = action.displayIcon(),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = action.displayLabel(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// endregion

// region 3. 热区单元格、手柄与工具函数

@Composable
private fun tapActionAccentColor(action: ReaderTapAction): Color = when (action) {
    ReaderTapAction.NextPage -> MaterialTheme.colorScheme.primary
    ReaderTapAction.PrevPage -> MaterialTheme.colorScheme.tertiary
    ReaderTapAction.ToggleControls -> MaterialTheme.colorScheme.primary
    ReaderTapAction.None -> MaterialTheme.colorScheme.outline
    ReaderTapAction.ToggleBookmark,
    ReaderTapAction.ToggleTheme,
    ReaderTapAction.ToggleTts,
    ReaderTapAction.ToggleAutoTurn -> MaterialTheme.colorScheme.secondary
}

@Composable
private fun TapZoneCell(
    action: ReaderTapAction,
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val containerColor = when (action) {
        ReaderTapAction.NextPage -> colors.primary.copy(alpha = if (isSelected) 0.28f else 0.18f)
        ReaderTapAction.PrevPage -> colors.tertiary.copy(alpha = if (isSelected) 0.24f else 0.14f)
        ReaderTapAction.ToggleControls -> if (isSelected) colors.primary.copy(alpha = 0.10f) else Color.Transparent
        ReaderTapAction.None -> colors.surfaceContainerLow.copy(alpha = if (isSelected) 0.88f else 0.68f)
        ReaderTapAction.ToggleBookmark,
        ReaderTapAction.ToggleTheme,
        ReaderTapAction.ToggleTts,
        ReaderTapAction.ToggleAutoTurn -> colors.secondary.copy(alpha = if (isSelected) 0.26f else 0.16f)
    }
    val contentColor = when (action) {
        ReaderTapAction.NextPage -> colors.primary
        ReaderTapAction.PrevPage -> colors.tertiary
        ReaderTapAction.ToggleControls -> if (isSelected) colors.primary else colors.onSurfaceVariant
        ReaderTapAction.None -> colors.outline
        ReaderTapAction.ToggleBookmark,
        ReaderTapAction.ToggleTheme,
        ReaderTapAction.ToggleTts,
        ReaderTapAction.ToggleAutoTurn -> colors.secondary
    }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(containerColor)
            .border(
                width = 0.5.dp,
                color = colors.outlineVariant.copy(alpha = 0.35f),
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(4.dp),
    ) {
        val showLabel = maxWidth >= 52.dp && maxHeight >= 46.dp
        val iconSize = when {
            showLabel -> 17.dp
            maxWidth >= 28.dp && maxHeight >= 28.dp -> 15.dp
            else -> 12.dp
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(iconSize),
            )
            if (showLabel) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun GridDividerHandle(
    isVertical: Boolean,
    fraction: Float,
    dimensionPx: Float,
    onDragStateChange: (Boolean) -> Unit,
    onDragToFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val touchSlopHalfDp = 20.dp
    val touchSlopHalfPx = with(density) { touchSlopHalfDp.toPx() }
    val currentFraction by rememberUpdatedState(fraction)
    val currentDimensionPx by rememberUpdatedState(dimensionPx)
    val currentOnDragStateChange by rememberUpdatedState(onDragStateChange)
    val currentOnDragToFraction by rememberUpdatedState(onDragToFraction)
    var isDragging by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .then(
                if (isVertical) {
                    Modifier.fillMaxHeight().width(touchSlopHalfDp * 2)
                } else {
                    Modifier.fillMaxWidth().height(touchSlopHalfDp * 2)
                }
            )
            .offset {
                val offsetPx = ((fraction * dimensionPx) - touchSlopHalfPx).roundToInt()
                if (isVertical) IntOffset(offsetPx, 0) else IntOffset(0, offsetPx)
            }
            .pointerInput(isVertical) {
                var rawFraction = 0f
                detectDragGestures(
                    onDragStart = {
                        rawFraction = currentFraction
                        isDragging = true
                        currentOnDragStateChange(true)
                    },
                    onDragEnd = {
                        isDragging = false
                        currentOnDragStateChange(false)
                    },
                    onDragCancel = {
                        isDragging = false
                        currentOnDragStateChange(false)
                    },
                ) { change, dragAmount ->
                    change.consume()
                    val dim = currentDimensionPx.coerceAtLeast(1f)
                    val delta = if (isVertical) dragAmount.x else dragAmount.y
                    rawFraction += delta / dim
                    currentOnDragToFraction(rawFraction)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val lineColor = if (isDragging) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
        }
        val lineThickness = if (isDragging) 1.8.dp else 1.dp
        Box(
            modifier = Modifier
                .then(
                    if (isVertical) {
                        Modifier.fillMaxHeight().width(lineThickness)
                    } else {
                        Modifier.fillMaxWidth().height(lineThickness)
                    }
                )
                .background(lineColor)
        )

        val pillShort = if (isDragging) 5.dp else 4.dp
        val pillLong = if (isDragging) 26.dp else 20.dp
        Box(
            modifier = Modifier
                .then(
                    if (isVertical) {
                        Modifier.width(pillShort).height(pillLong)
                    } else {
                        Modifier.width(pillLong).height(pillShort)
                    }
                )
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape)
        )
    }
}

private fun snapGridBound(raw: Float, minBound: Float, maxBound: Float): Float {
    val clamped = raw.coerceIn(minBound, maxBound)
    for (snapPoint in ControlsDefaults.GridSnapPoints) {
        if (snapPoint in minBound..maxBound && abs(clamped - snapPoint) <= ControlsDefaults.GridSnapThreshold) {
            return snapPoint
        }
    }
    return clamped
}

private fun formatSplitPercentages(first: Float, second: Float): Triple<Int, Int, Int> {
    val p1 = (first * 100f).roundToInt()
    val p3 = ((1f - second) * 100f).roundToInt()
    val p2 = (100 - p1 - p3).coerceAtLeast(0)
    return Triple(p1, p2, p3)
}

@Composable
private fun gridCellPositionLabel(index: Int): String = when (index) {
    0 -> stringResource(R.string.reader_settings_tap_zone_cell_top_left)
    1 -> stringResource(R.string.reader_settings_tap_zone_cell_top_center)
    2 -> stringResource(R.string.reader_settings_tap_zone_cell_top_right)
    3 -> stringResource(R.string.reader_settings_tap_zone_cell_mid_left)
    4 -> stringResource(R.string.reader_settings_tap_zone_cell_center)
    5 -> stringResource(R.string.reader_settings_tap_zone_cell_mid_right)
    6 -> stringResource(R.string.reader_settings_tap_zone_cell_bottom_left)
    7 -> stringResource(R.string.reader_settings_tap_zone_cell_bottom_center)
    else -> stringResource(R.string.reader_settings_tap_zone_cell_bottom_right)
}

private fun resolveEffectiveAction(
    action: ReaderTapAction,
    oneHandedMode: Boolean,
    swapTapZones: Boolean
): ReaderTapAction = when {
    !action.isTurnAction -> action
    oneHandedMode -> ReaderTapAction.NextPage
    swapTapZones -> if (action == ReaderTapAction.PrevPage) ReaderTapAction.NextPage else ReaderTapAction.PrevPage
    else -> action
}

@Composable
private fun ReaderTapAction.displayLabel(): String = when (this) {
    ReaderTapAction.None -> stringResource(R.string.reader_settings_tap_zone_none)
    ReaderTapAction.NextPage -> stringResource(R.string.reader_settings_tap_zone_next)
    ReaderTapAction.PrevPage -> stringResource(R.string.reader_settings_tap_zone_prev)
    ReaderTapAction.ToggleControls -> stringResource(R.string.reader_settings_tap_zone_menu)
    ReaderTapAction.ToggleBookmark -> stringResource(R.string.reader_settings_tap_zone_bookmark)
    ReaderTapAction.ToggleTheme -> stringResource(R.string.reader_settings_tap_zone_theme)
    ReaderTapAction.ToggleTts -> stringResource(R.string.reader_settings_tap_zone_tts)
    ReaderTapAction.ToggleAutoTurn -> stringResource(R.string.reader_settings_tap_zone_auto_turn)
}

private fun ReaderTapAction.displayIcon(): ImageVector = when (this) {
    ReaderTapAction.None -> AperireIcons.Block
    ReaderTapAction.NextPage -> AperireIcons.ArrowForward
    ReaderTapAction.PrevPage -> AperireIcons.ArrowBack
    ReaderTapAction.ToggleControls -> AperireIcons.Menu
    ReaderTapAction.ToggleBookmark -> AperireIcons.Bookmark
    ReaderTapAction.ToggleTheme -> AperireIcons.Contrast
    ReaderTapAction.ToggleTts -> AperireIcons.Headphones
    ReaderTapAction.ToggleAutoTurn -> AperireIcons.Autoplay
}

@Preview(name = "Controls Settings Content Preview", showBackground = true, heightDp = 960)
@Composable
private fun ControlsSettingsContentPreview() {
    AperireTheme {
        ControlsSettingsContent(
            settingsProvider = { ReadingSettings() },
            onAction = {}
        )
    }
}

@Preview(name = "Tap Zone Gallery All Cards Preview", showBackground = true, widthDp = 640)
@Composable
private fun TapZoneGalleryAllCardsPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PageTurnAnimationSelectorItem(
                    selectedAnimation = PageTurnAnimation.Curl,
                    isRtl = false,
                    onSelectAnimation = {},
                )
                TapZoneCardGallery(
                    config = ReadingSettings(tapZoneLayout = TapZoneLayout.RightHandedL).toTapZonePreviewConfig(),
                    isRtl = false,
                    onSelectLayout = {},
                    onOpenCustomGridEditor = {},
                )
            }
        }
    }
}

@Preview(name = "Custom Tap Grid Corner Selection Preview", showBackground = true, widthDp = 411)
@Composable
private fun CustomTapGridCornerSelectionPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            CustomTapGridEditorContent(
                initialSettings = ReadingSettings(
                    tapZoneLayout = TapZoneLayout.Custom,
                    oneHandedMode = true,
                ),
                initialSelectedIndices = setOf(0),
                onSave = { _, _, _, _, _ -> },
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Preview(name = "Custom Tap Grid Multi-Select Preview", showBackground = true, widthDp = 411)
@Composable
private fun CustomTapGridMultiSelectPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            CustomTapGridEditorContent(
                initialSettings = ReadingSettings(
                    tapZoneLayout = TapZoneLayout.Custom,
                ),
                initialSelectedIndices = setOf(2, 5, 6, 7, 8),
                initialMultiSelect = true,
                onSave = { _, _, _, _, _ -> },
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

// endregion
