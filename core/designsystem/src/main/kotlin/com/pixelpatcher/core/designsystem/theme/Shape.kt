package com.pixelpatcher.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

val PixelShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * Android 16 / 17 Settings-style segmented container corner shapes:
 * Large outer radius (24.dp) and subtle inner radius (6.dp) paired with a 2.dp gap.
 */
object SegmentedGroupShapes {
    val OuterRadius = 24.dp
    val InnerRadius = 6.dp
    val ItemGap = 2.dp

    val Single: Shape = RoundedCornerShape(OuterRadius)
    val Top: Shape = RoundedCornerShape(
        topStart = OuterRadius,
        topEnd = OuterRadius,
        bottomStart = InnerRadius,
        bottomEnd = InnerRadius
    )
    val Middle: Shape = RoundedCornerShape(InnerRadius)
    val Bottom: Shape = RoundedCornerShape(
        topStart = InnerRadius,
        topEnd = InnerRadius,
        bottomStart = OuterRadius,
        bottomEnd = OuterRadius
    )

    fun forIndex(index: Int, totalCount: Int): Shape = when {
        totalCount <= 1 -> Single
        index == 0 -> Top
        index == totalCount - 1 -> Bottom
        else -> Middle
    }
}
