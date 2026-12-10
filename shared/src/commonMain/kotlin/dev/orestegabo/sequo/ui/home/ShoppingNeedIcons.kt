package dev.orestegabo.sequo.ui.home

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.HomeShoppingNeed

internal fun HomeShoppingNeed.drawerIcon(): ImageVector = when (this) {
    HomeShoppingNeed.BackToSchool -> schoolBackpack
    HomeShoppingNeed.SetUpHome -> homeArmchair
    HomeShoppingNeed.WorkFromHome -> workDesk
    HomeShoppingNeed.WelcomeBaby -> babyOnesie
    HomeShoppingNeed.GiftsAndCelebrations -> ribbonGift
    HomeShoppingNeed.CookAMeal -> cookingPot
    HomeShoppingNeed.GetActive -> dumbbell
}

private val schoolBackpack = shoppingNeedIcon("ShoppingNeed.Backpack") {
    moveTo(4.6f, 12.2f)
    curveTo(4.6f, 8.2f, 7.4f, 6f, 12f, 6f)
    curveTo(16.6f, 6f, 19.4f, 8.2f, 19.4f, 12.2f)
    verticalLineTo(18.8f)
    quadTo(19.4f, 21f, 17.2f, 21f)
    horizontalLineTo(6.8f)
    quadTo(4.6f, 21f, 4.6f, 18.8f)
    close()

    moveTo(9.6f, 6.2f)
    verticalLineTo(4.9f)
    quadTo(9.6f, 3.1f, 11.4f, 3.1f)
    horizontalLineTo(12.6f)
    quadTo(14.4f, 3.1f, 14.4f, 4.9f)
    verticalLineTo(6.2f)

    moveTo(9.4f, 10f)
    horizontalLineTo(14.6f)
    moveTo(9.2f, 13.5f)
    horizontalLineTo(14.8f)
    quadTo(16.1f, 13.5f, 16.1f, 14.8f)
    verticalLineTo(16.6f)
    quadTo(16.1f, 17.9f, 14.8f, 17.9f)
    horizontalLineTo(9.2f)
    quadTo(7.9f, 17.9f, 7.9f, 16.6f)
    verticalLineTo(14.8f)
    quadTo(7.9f, 13.5f, 9.2f, 13.5f)
    close()
}

private val homeArmchair = shoppingNeedIcon("ShoppingNeed.Armchair") {
    moveTo(6.9f, 10.7f)
    verticalLineTo(7.2f)
    quadTo(6.9f, 4.5f, 9.6f, 4.5f)
    horizontalLineTo(14.4f)
    quadTo(17.1f, 4.5f, 17.1f, 7.2f)
    verticalLineTo(10.7f)

    moveTo(3.2f, 12.4f)
    curveTo(3.2f, 11f, 3.9f, 10.1f, 5.1f, 10.1f)
    curveTo(6.3f, 10.1f, 7f, 11f, 7f, 12.4f)
    verticalLineTo(14.7f)
    horizontalLineTo(17f)
    verticalLineTo(12.4f)
    curveTo(17f, 11f, 17.7f, 10.1f, 18.9f, 10.1f)
    curveTo(20.1f, 10.1f, 20.8f, 11f, 20.8f, 12.4f)
    verticalLineTo(16.9f)
    quadTo(20.8f, 18.8f, 18.9f, 18.8f)
    horizontalLineTo(5.1f)
    quadTo(3.2f, 18.8f, 3.2f, 16.9f)
    close()

    moveTo(6.4f, 18.8f)
    lineTo(5.8f, 21.1f)
    moveTo(17.6f, 18.8f)
    lineTo(18.2f, 21.1f)
}

private val workDesk = shoppingNeedIcon("ShoppingNeed.Desk") {
    moveTo(7.4f, 3.7f)
    horizontalLineTo(16.6f)
    quadTo(18.2f, 3.7f, 18.2f, 5.3f)
    verticalLineTo(10.7f)
    quadTo(18.2f, 12.3f, 16.6f, 12.3f)
    horizontalLineTo(7.4f)
    quadTo(5.8f, 12.3f, 5.8f, 10.7f)
    verticalLineTo(5.3f)
    quadTo(5.8f, 3.7f, 7.4f, 3.7f)
    close()

    moveTo(12f, 12.3f)
    verticalLineTo(16.2f)
    moveTo(3.2f, 16.2f)
    horizontalLineTo(20.8f)
    moveTo(5.5f, 16.2f)
    verticalLineTo(21f)
    moveTo(18.5f, 16.2f)
    verticalLineTo(21f)
}

private val babyOnesie = shoppingNeedIcon("ShoppingNeed.Onesie") {
    moveTo(8.3f, 4.1f)
    lineTo(4.8f, 5.3f)
    lineTo(2.9f, 9.6f)
    lineTo(6.3f, 11.4f)
    lineTo(7.8f, 9.3f)
    verticalLineTo(15.7f)
    quadTo(7.8f, 16.9f, 6.9f, 17.6f)
    quadTo(8.2f, 21f, 11f, 21f)
    horizontalLineTo(13f)
    quadTo(15.8f, 21f, 17.1f, 17.6f)
    quadTo(16.2f, 16.9f, 16.2f, 15.7f)
    verticalLineTo(9.3f)
    lineTo(17.7f, 11.4f)
    lineTo(21.1f, 9.6f)
    lineTo(19.2f, 5.3f)
    lineTo(15.7f, 4.1f)
    quadTo(14.7f, 6.7f, 12f, 6.7f)
    quadTo(9.3f, 6.7f, 8.3f, 4.1f)
    close()

    moveTo(7.8f, 15.7f)
    quadTo(10.2f, 15.8f, 10.8f, 18.1f)
    horizontalLineTo(13.2f)
    quadTo(13.8f, 15.8f, 16.2f, 15.7f)
}

private val ribbonGift = shoppingNeedIcon("ShoppingNeed.Gift") {
    moveTo(4.8f, 11.9f)
    verticalLineTo(19.4f)
    quadTo(4.8f, 21f, 6.4f, 21f)
    horizontalLineTo(17.6f)
    quadTo(19.2f, 21f, 19.2f, 19.4f)
    verticalLineTo(11.9f)

    moveTo(4.4f, 8.1f)
    horizontalLineTo(19.6f)
    quadTo(21f, 8.1f, 21f, 9.5f)
    verticalLineTo(10.5f)
    quadTo(21f, 11.9f, 19.6f, 11.9f)
    horizontalLineTo(4.4f)
    quadTo(3f, 11.9f, 3f, 10.5f)
    verticalLineTo(9.5f)
    quadTo(3f, 8.1f, 4.4f, 8.1f)
    close()

    moveTo(12f, 21f)
    verticalLineTo(8.1f)
    curveTo(9.2f, 8.1f, 6.3f, 7.1f, 6.3f, 5.2f)
    quadTo(6.3f, 3.3f, 8.2f, 3.3f)
    curveTo(10f, 3.3f, 11.2f, 5.3f, 12f, 8.1f)
    curveTo(12.8f, 5.3f, 14f, 3.3f, 15.8f, 3.3f)
    quadTo(17.7f, 3.3f, 17.7f, 5.2f)
    curveTo(17.7f, 7.1f, 14.8f, 8.1f, 12f, 8.1f)
}

private val cookingPot = shoppingNeedIcon("ShoppingNeed.CookingPot") {
    moveTo(5.5f, 11.1f)
    verticalLineTo(17.4f)
    quadTo(5.5f, 20.8f, 8.9f, 20.8f)
    horizontalLineTo(15.1f)
    quadTo(18.5f, 20.8f, 18.5f, 17.4f)
    verticalLineTo(11.1f)

    moveTo(3.9f, 11.1f)
    horizontalLineTo(20.1f)
    moveTo(8.2f, 11.1f)
    quadTo(8.7f, 8.5f, 12f, 8.5f)
    quadTo(15.3f, 8.5f, 15.8f, 11.1f)

    moveTo(3.1f, 13.9f)
    horizontalLineTo(5.5f)
    moveTo(18.5f, 13.9f)
    horizontalLineTo(20.9f)

    moveTo(9.9f, 6f)
    curveTo(11.4f, 4.8f, 8.8f, 4.5f, 10.1f, 3.2f)
    moveTo(14.1f, 6f)
    curveTo(15.6f, 4.8f, 13f, 4.5f, 14.3f, 3.2f)
}

private val dumbbell = shoppingNeedIcon("ShoppingNeed.Dumbbell") {
    moveTo(5.9f, 6.5f)
    horizontalLineTo(7.1f)
    quadTo(8.4f, 6.5f, 8.4f, 7.8f)
    verticalLineTo(16.2f)
    quadTo(8.4f, 17.5f, 7.1f, 17.5f)
    horizontalLineTo(5.9f)
    quadTo(4.6f, 17.5f, 4.6f, 16.2f)
    verticalLineTo(7.8f)
    quadTo(4.6f, 6.5f, 5.9f, 6.5f)
    close()

    moveTo(16.9f, 6.5f)
    horizontalLineTo(18.1f)
    quadTo(19.4f, 6.5f, 19.4f, 7.8f)
    verticalLineTo(16.2f)
    quadTo(19.4f, 17.5f, 18.1f, 17.5f)
    horizontalLineTo(16.9f)
    quadTo(15.6f, 17.5f, 15.6f, 16.2f)
    verticalLineTo(7.8f)
    quadTo(15.6f, 6.5f, 16.9f, 6.5f)
    close()

    moveTo(8.4f, 12f)
    horizontalLineTo(15.6f)
    moveTo(4.6f, 9.3f)
    horizontalLineTo(3.8f)
    quadTo(2.7f, 9.3f, 2.7f, 10.4f)
    verticalLineTo(13.6f)
    quadTo(2.7f, 14.7f, 3.8f, 14.7f)
    horizontalLineTo(4.6f)
    moveTo(19.4f, 9.3f)
    horizontalLineTo(20.2f)
    quadTo(21.3f, 9.3f, 21.3f, 10.4f)
    verticalLineTo(13.6f)
    quadTo(21.3f, 14.7f, 20.2f, 14.7f)
    horizontalLineTo(19.4f)
}

private fun shoppingNeedIcon(name: String, outline: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.75f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            outline()
        }
    }.build()
