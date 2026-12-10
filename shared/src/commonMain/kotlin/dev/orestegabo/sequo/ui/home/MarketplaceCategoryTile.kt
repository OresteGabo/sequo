package dev.orestegabo.sequo.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.model.SequoShopType
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import sequo.shared.generated.resources.*

private val tileShape = RoundedCornerShape(22.dp)

@Composable
internal fun MarketplaceCategoryTile(
    type: SequoShopType,
    selected: Boolean,
    pinned: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val artwork = categoryArtwork(type.key, type.accent)
    val dark = colors.surface.luminance() < 0.5f
    val top = lerp(colors.surface, artwork.tint, if (dark) 0.18f else 0.23f)
    val bottom = lerp(colors.surface, artwork.tint, if (dark) 0.35f else 0.47f)
    val outline by animateColorAsState(
        targetValue = if (selected) colors.primary else lerp(bottom, artwork.tint, 0.26f),
        label = "Category outline",
    )

    Box(
        modifier = modifier.size(width = 70.dp, height = 66.dp)
            .clip(tileShape)
            .background(Brush.linearGradient(listOf(top, bottom)))
            .border(if (selected) 2.dp else 1.dp, outline, tileShape)
            .drawBehind {
                drawCircle(
                    color = Color.White.copy(alpha = if (dark) 0.07f else 0.38f),
                    radius = 23.dp.toPx(),
                    center = Offset(size.width * 0.51f, size.height * 0.47f),
                )
                val speck = lerp(bottom, colors.onSurface, if (dark) 0.26f else 0.18f)
                drawCircle(speck, 1.4.dp.toPx(), Offset(size.width * 0.20f, size.height * 0.26f))
                drawCircle(speck, 1.dp.toPx(), Offset(size.width * 0.81f, size.height * 0.70f))
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(artwork.drawable),
            contentDescription = null,
            modifier = Modifier.size(60.dp),
        )
        if (pinned) {
            Box(
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(18.dp)
                    .background(if (selected) colors.primary else colors.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.PushPin,
                    contentDescription = null,
                    modifier = Modifier.size(11.dp),
                    tint = if (selected) colors.onPrimary else colors.primary,
                )
            }
        }
    }
}

private data class CategoryArtwork(val drawable: DrawableResource, val tint: Color)

private fun categoryArtwork(key: String, accent: Color): CategoryArtwork = when (key.lowercase()) {
    "food" -> CategoryArtwork(Res.drawable.category_food, Color(0xFFF9BA9F))
    "grocery" -> CategoryArtwork(Res.drawable.category_grocery, Color(0xFFB7DA8E))
    "fashion" -> CategoryArtwork(Res.drawable.category_fashion, Color(0xFFD1BBF0))
    "footwear", "shoes" -> CategoryArtwork(Res.drawable.category_footwear, Color(0xFF9DDED7))
    "electronics" -> CategoryArtwork(Res.drawable.category_electronics, Color(0xFFA8CCEF))
    "pharmacy" -> CategoryArtwork(Res.drawable.category_pharmacy, Color(0xFFB3DEB3))
    "beauty" -> CategoryArtwork(Res.drawable.category_beauty, Color(0xFFF5B7CB))
    "home", "baby" -> CategoryArtwork(Res.drawable.category_home, Color(0xFFF0CB87))
    "accessories" -> CategoryArtwork(Res.drawable.category_accessories, Color(0xFFC9C0EE))
    "sports" -> CategoryArtwork(Res.drawable.category_sports, Color(0xFFCEE49C))
    "bakery" -> CategoryArtwork(Res.drawable.category_bakery, Color(0xFFF2C68C))
    "bargains" -> CategoryArtwork(Res.drawable.category_bargains, Color(0xFFF3BA9E))
    else -> CategoryArtwork(Res.drawable.category_market, accent)
}
