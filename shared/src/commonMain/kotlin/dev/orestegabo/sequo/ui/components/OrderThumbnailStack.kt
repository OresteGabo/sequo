package dev.orestegabo.sequo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.ui.catalog.CatalogProductImage

@Composable
internal fun OrderThumbnailStack(
    products: List<SequoProduct?>,
    itemCount: Int,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val background = if (colors.background.luminance() < 0.5f) colors.surfaceContainerHigh else Color(0xFFF3F2EE)
    val stacked = products.size >= 2 && itemCount >= 2
    val visible = if (stacked) 2 else 1
    val remaining = itemCount.coerceAtLeast(visible) - visible
    Box(
        modifier = modifier.size(width = 41.dp, height = 58.dp).clearAndSetSemantics { },
    ) {
        val primaryAlignment = if (stacked) Alignment.TopStart else Alignment.Center
        OrderThumbnail(products.firstOrNull(), background, Modifier.align(primaryAlignment).size(38.dp))
        if (stacked) {
            OrderThumbnail(
                product = products[1],
                background = background,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 1.dp).size(23.dp),
                border = BorderStroke(1.dp, colors.surface),
            )
        }
        if (remaining > 0) {
            Surface(
                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 1.dp),
                shape = CircleShape,
                color = Color(0xFF212521),
                contentColor = Color.White,
                border = BorderStroke(1.dp, Color.White),
            ) {
                Box(Modifier.defaultMinSize(minWidth = 17.dp, minHeight = 17.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "+$remaining",
                        modifier = Modifier.padding(horizontal = 3.dp),
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun OrderThumbnail(
    product: SequoProduct?,
    background: Color,
    modifier: Modifier,
    border: BorderStroke? = null,
) {
    val shape = RoundedCornerShape(6.dp)
    Surface(modifier, shape = shape, color = background, border = border) {
        val content = Modifier.fillMaxSize().padding(if (border == null) 0.dp else 1.dp).clip(shape)
        if (product != null) {
            CatalogProductImage(product, content, ContentScale.Crop, contentDescription = null)
        } else {
            Box(content, contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Outlined.Inventory2,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
