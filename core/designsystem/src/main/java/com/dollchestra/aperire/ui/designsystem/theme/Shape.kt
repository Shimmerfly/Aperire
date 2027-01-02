package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

val PillShape = CircleShape
val CardShape = RoundedCornerShape(16.dp)
val DialogShape = RoundedCornerShape(32.dp)
val DockShape = RoundedCornerShape(36.dp)
val SheetShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
val HoverStateLayerShape = RoundedCornerShape(4.dp)

/** 日本标准文库本（Bunkobon / A6 判）物理高宽黄金比例（1 : √2 ≈ 0.7071f）。 */
const val BUNKOBON_ASPECT_RATIO = 1f / 1.41421356f

/** 实体拟物书籍轮廓：书脊（左侧）平直硬朗（2dp），切口翻页（右侧）精细倒角（3dp）。 */
val SkeuomorphicBookShape = RoundedCornerShape(
    topStart = 2.dp,
    bottomStart = 2.dp,
    topEnd = 3.dp,
    bottomEnd = 3.dp
)

val FlatBookShape = RoundedCornerShape(6.dp)

fun bookCoverShape(skeuomorphic: Boolean): RoundedCornerShape =
    if (skeuomorphic) SkeuomorphicBookShape else FlatBookShape
