package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens

internal const val ListDisabledAlpha = 0.38f
internal val ListOuterCorner = 16.dp
internal val ListInnerCorner = 4.dp
private val PressedInnerCorner = 12.dp
private val PressedOuterCornerDelta = 2.dp
private val PressedStandaloneCornerDelta = 4.dp
private val PressedCornerMax = 22.dp

private val SingleSegmentShape: CornerBasedShape = RoundedCornerShape(ListOuterCorner)
private val TopSegmentShape: CornerBasedShape = RoundedCornerShape(
    topStart = ListOuterCorner,
    topEnd = ListOuterCorner,
    bottomStart = ListInnerCorner,
    bottomEnd = ListInnerCorner,
)
private val BottomSegmentShape: CornerBasedShape = RoundedCornerShape(
    topStart = ListInnerCorner,
    topEnd = ListInnerCorner,
    bottomStart = ListOuterCorner,
    bottomEnd = ListOuterCorner,
)
private val MiddleSegmentShape: CornerBasedShape = RoundedCornerShape(ListInnerCorner)

private val PressedSingleSegmentShape: CornerBasedShape = RoundedCornerShape(20.dp)
private val PressedTopSegmentShape: CornerBasedShape = RoundedCornerShape(
    topStart = 18.dp,
    topEnd = 18.dp,
    bottomStart = PressedInnerCorner,
    bottomEnd = PressedInnerCorner,
)
private val PressedBottomSegmentShape: CornerBasedShape = RoundedCornerShape(
    topStart = PressedInnerCorner,
    topEnd = PressedInnerCorner,
    bottomStart = 18.dp,
    bottomEnd = 18.dp,
)
private val PressedMiddleSegmentShape: CornerBasedShape = RoundedCornerShape(PressedInnerCorner)

val StandaloneListShape: CornerBasedShape = SingleSegmentShape

object AperireListSpacing {
    val SettingsGroupGap: Dp = 13.dp
    val SettingsHeaderGap: Dp = 8.dp
    val ItemGap: Dp = 2.dp
    val HeaderBottomGap: Dp = 6.dp
    val BlockGap: Dp = 10.dp
    val SectionGap: Dp = 20.dp
}

@Immutable
data class AperireListItemShapes(
    val shape: CornerBasedShape,
    val pressedShape: CornerBasedShape,
    val selectedShape: CornerBasedShape = shape,
)

@Immutable
data class AperireListItemColors(
    val containerColor: Color,
    val contentColor: Color,
    val leadingContentColor: Color = contentColor,
    val supportingContentColor: Color,
    val trailingContentColor: Color,
    val selectedContainerColor: Color,
    val selectedContentColor: Color,
    val selectedLeadingContentColor: Color = selectedContentColor,
    val selectedSupportingContentColor: Color = selectedContentColor.copy(alpha = 0.8f),
    val selectedTrailingContentColor: Color = selectedContentColor,
    val disabledContainerColor: Color = containerColor.copy(alpha = ListDisabledAlpha),
    val disabledContentColor: Color = contentColor.copy(alpha = ListDisabledAlpha),
    val disabledSupportingContentColor: Color = supportingContentColor.copy(alpha = ListDisabledAlpha),
    val disabledTrailingContentColor: Color = trailingContentColor.copy(alpha = ListDisabledAlpha),
)

private val SingleListItemShapes = AperireListItemShapes(SingleSegmentShape, PressedSingleSegmentShape)
private val TopListItemShapes = AperireListItemShapes(TopSegmentShape, PressedTopSegmentShape)
private val BottomListItemShapes = AperireListItemShapes(BottomSegmentShape, PressedBottomSegmentShape)
private val MiddleListItemShapes = AperireListItemShapes(MiddleSegmentShape, PressedMiddleSegmentShape)

internal val LocalListItemShapes = compositionLocalOf<AperireListItemShapes?> { null }
val LocalListItemShape = compositionLocalOf<CornerBasedShape?> { null }
internal val LocalListContainerColor = compositionLocalOf<Color?> { null }

private object ZeroFloatState : State<Float> {
    override val value: Float = 0f
}

@Composable
fun defaultListContainerColor(): Color =
    LocalListContainerColor.current ?: MaterialTheme.colorScheme.surfaceBright

@Composable
fun currentListItemShapes(): AperireListItemShapes =
    LocalListItemShapes.current ?: SingleListItemShapes

@Composable
fun aperireListColors(
    containerColor: Color = defaultListContainerColor(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    leadingContentColor: Color = contentColor,
    supportingContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailingContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    selectedContainerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    selectedContentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    selectedLeadingContentColor: Color = selectedContentColor,
    selectedSupportingContentColor: Color = selectedContentColor.copy(alpha = 0.8f),
    selectedTrailingContentColor: Color = MaterialTheme.colorScheme.primary,
): AperireListItemColors = AperireListItemColors(
    containerColor = containerColor,
    contentColor = contentColor,
    leadingContentColor = leadingContentColor,
    supportingContentColor = supportingContentColor,
    trailingContentColor = trailingContentColor,
    selectedContainerColor = selectedContainerColor,
    selectedContentColor = selectedContentColor,
    selectedLeadingContentColor = selectedLeadingContentColor,
    selectedSupportingContentColor = selectedSupportingContentColor,
    selectedTrailingContentColor = selectedTrailingContentColor,
)

internal fun listItemShapeForPosition(isTop: Boolean, isBottom: Boolean): CornerBasedShape = when {
    isTop && isBottom -> SingleSegmentShape
    isTop -> TopSegmentShape
    isBottom -> BottomSegmentShape
    else -> MiddleSegmentShape
}

internal fun pressedListItemShapeForPosition(isTop: Boolean, isBottom: Boolean): CornerBasedShape = when {
    isTop && isBottom -> PressedSingleSegmentShape
    isTop -> PressedTopSegmentShape
    isBottom -> PressedBottomSegmentShape
    else -> PressedMiddleSegmentShape
}

internal fun listItemShapesForPosition(isTop: Boolean, isBottom: Boolean): AperireListItemShapes = when {
    isTop && isBottom -> SingleListItemShapes
    isTop -> TopListItemShapes
    isBottom -> BottomListItemShapes
    else -> MiddleListItemShapes
}

fun listItemShape(index: Int, count: Int): CornerBasedShape = listItemShapeForPosition(
    isTop = index == 0,
    isBottom = count <= 1 || index == count - 1,
)

fun aperireListShapes(index: Int, count: Int): AperireListItemShapes = listItemShapesForPosition(
    isTop = index == 0,
    isBottom = count <= 1 || index == count - 1,
)

internal fun resolvePressedCornerDps(
    isTop: Boolean,
    isBottom: Boolean,
    outerCorner: Dp = ListOuterCorner,
    innerCorner: Dp = ListInnerCorner,
): Pair<Dp, Dp> {
    val pressedInner = maxOf(innerCorner, minOf(outerCorner, PressedInnerCorner))
    val pressedOuter = (outerCorner + PressedOuterCornerDelta).coerceAtMost(PressedCornerMax)
    val pressedStandalone = (outerCorner + PressedStandaloneCornerDelta).coerceAtMost(PressedCornerMax)
    return when {
        isTop && isBottom -> pressedStandalone to pressedStandalone
        isTop -> pressedOuter to pressedInner
        isBottom -> pressedInner to pressedOuter
        else -> pressedInner to pressedInner
    }
}

@Composable
fun rememberAnimatedVerticalCornersShape(
    topCorner: Dp,
    bottomCorner: Dp,
    labelPrefix: String = "list_vertical_corners",
): CornerBasedShape {
    val topCornerState = animateDpAsState(
        targetValue = topCorner,
        animationSpec = MotionTokens.expressiveCorner(),
        label = "${labelPrefix}_top_corner",
    )
    val bottomCornerState = animateDpAsState(
        targetValue = bottomCorner,
        animationSpec = MotionTokens.expressiveCorner(),
        label = "${labelPrefix}_bottom_corner",
    )
    // Defer animated State reads to Draw/Outline phase via CornerSize to avoid per-frame recomposition.
    return remember(topCornerState, bottomCornerState) {
        val topSize = object : CornerSize {
            override fun toPx(shapeSize: Size, density: Density): Float =
                with(density) { topCornerState.value.toPx() }
        }
        val bottomSize = object : CornerSize {
            override fun toPx(shapeSize: Size, density: Density): Float =
                with(density) { bottomCornerState.value.toPx() }
        }
        RoundedCornerShape(
            topStart = topSize,
            topEnd = topSize,
            bottomStart = bottomSize,
            bottomEnd = bottomSize,
        )
    }
}

@Composable
fun rememberAnimatedListItemShapes(
    isTop: Boolean,
    isBottom: Boolean,
    labelPrefix: String = "list_item",
): AperireListItemShapes {
    val baseShape = rememberAnimatedVerticalCornersShape(
        topCorner = if (isTop) ListOuterCorner else ListInnerCorner,
        bottomCorner = if (isBottom) ListOuterCorner else ListInnerCorner,
        labelPrefix = labelPrefix,
    )
    val pressedShape = pressedListItemShapeForPosition(isTop = isTop, isBottom = isBottom)
    return remember(baseShape, pressedShape) {
        AperireListItemShapes(shape = baseShape, pressedShape = pressedShape)
    }
}

@Composable
fun rememberReorderableListShapes(
    index: Int,
    count: Int,
    isPressed: Boolean,
    isDragged: Boolean,
    draggedCorner: Dp = (ListOuterCorner + PressedStandaloneCornerDelta).coerceAtMost(PressedCornerMax),
): AperireListItemShapes {
    val isTop = index == 0
    val isBottom = count <= 1 || index == count - 1
    val (targetTopCorner, targetBottomCorner) = when {
        isDragged -> draggedCorner to draggedCorner
        isPressed -> resolvePressedCornerDps(isTop, isBottom)
        else -> (if (isTop) ListOuterCorner else ListInnerCorner) to (if (isBottom) ListOuterCorner else ListInnerCorner)
    }
    val animatedShape = rememberAnimatedVerticalCornersShape(
        topCorner = targetTopCorner,
        bottomCorner = targetBottomCorner,
        labelPrefix = "list_reorder_item",
    )
    return remember(animatedShape) {
        AperireListItemShapes(shape = animatedShape, pressedShape = animatedShape)
    }
}

@Stable
internal class ListItemPressState(
    val activeShape: Shape,
    val pressProgress: State<Float>,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun rememberListItemPressState(
    interactionSource: MutableInteractionSource,
    restShape: Shape,
    pressedShape: Shape,
    enabled: Boolean,
    animatePressProgress: Boolean = false,
): ListItemPressState {
    val needsCornerMorph = restShape != pressedShape
    val activePressed = if (enabled && (animatePressProgress || needsCornerMorph)) {
        val isPressed by interactionSource.collectIsPressedAsState()
        isPressed
    } else {
        false
    }

    val choreographyProgress: State<Float> = if (animatePressProgress) {
        animateFloatAsState(
            targetValue = if (activePressed) 1f else 0f,
            animationSpec = MotionTokens.BouncyInteractiveFloat,
            label = "list_press_choreography",
        )
    } else {
        ZeroFloatState
    }

    val activeShape = if (needsCornerMorph) {
        val cornerProgress = animateFloatAsState(
            targetValue = if (activePressed) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "list_press_corner",
        )
        val cornerProgressProvider = remember(cornerProgress) { { cornerProgress.value } }
        rememberMorphingCornerShape(
            restShape = restShape,
            pressedShape = pressedShape,
            progressProvider = cornerProgressProvider,
        )
    } else {
        restShape
    }

    return remember(activeShape, choreographyProgress) {
        ListItemPressState(
            activeShape = activeShape,
            pressProgress = choreographyProgress,
        )
    }
}

@Composable
internal fun rememberMorphingCornerShape(
    restShape: Shape,
    pressedShape: Shape,
    progressProvider: () -> Float,
): Shape = remember(restShape, pressedShape, progressProvider) {
    if (restShape == pressedShape || restShape !is RoundedCornerShape || pressedShape !is RoundedCornerShape) {
        restShape
    } else {
        MorphingCornerShape(
            start = restShape,
            end = pressedShape,
            progressProvider = progressProvider,
        )
    }
}

@Stable
internal class MorphingCornerShape(
    val start: RoundedCornerShape,
    val end: RoundedCornerShape,
    private val progressProvider: () -> Float,
) : Shape {
    fun currentProgress(): Float = progressProvider().coerceIn(0f, 1f)

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val p = currentProgress()
        val topStart: Float
        val topEnd: Float
        val bottomEnd: Float
        val bottomStart: Float
        when {
            p <= 0.001f -> {
                topStart = start.topStart.toPx(size, density)
                topEnd = start.topEnd.toPx(size, density)
                bottomEnd = start.bottomEnd.toPx(size, density)
                bottomStart = start.bottomStart.toPx(size, density)
            }
            p >= 0.999f -> {
                topStart = end.topStart.toPx(size, density)
                topEnd = end.topEnd.toPx(size, density)
                bottomEnd = end.bottomEnd.toPx(size, density)
                bottomStart = end.bottomStart.toPx(size, density)
            }
            else -> {
                topStart = lerp(start.topStart.toPx(size, density), end.topStart.toPx(size, density), p)
                topEnd = lerp(start.topEnd.toPx(size, density), end.topEnd.toPx(size, density), p)
                bottomEnd = lerp(start.bottomEnd.toPx(size, density), end.bottomEnd.toPx(size, density), p)
                bottomStart = lerp(start.bottomStart.toPx(size, density), end.bottomStart.toPx(size, density), p)
            }
        }
        val isLtr = layoutDirection == LayoutDirection.Ltr
        return Outline.Rounded(
            RoundRect(
                rect = size.toRect(),
                topLeft = CornerRadius(if (isLtr) topStart else topEnd),
                topRight = CornerRadius(if (isLtr) topEnd else topStart),
                bottomRight = CornerRadius(if (isLtr) bottomEnd else bottomStart),
                bottomLeft = CornerRadius(if (isLtr) bottomStart else bottomEnd),
            ),
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MorphingCornerShape) return false
        return start == other.start && end == other.end && progressProvider === other.progressProvider
    }

    override fun hashCode(): Int {
        var result = start.hashCode()
        result = 31 * result + end.hashCode()
        result = 31 * result + System.identityHashCode(progressProvider)
        return result
    }
}
