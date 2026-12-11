package dev.orestegabo.sequo.ui.basket

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.settings.appText
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

internal enum class CartPromoCodeResult(val message: StringResource) {
    Applied(Res.string.cart_promo_applied),
    Invalid(Res.string.cart_promo_invalid),
    Unavailable(Res.string.cart_promo_unavailable),
    Failed(Res.string.cart_promo_failed),
}

@Composable
internal fun CartPromoCodeCard(
    code: String,
    result: CartPromoCodeResult?,
    enabled: Boolean,
    applying: Boolean,
    onCodeChange: (String) -> Unit,
    onApply: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val hint = appText(Res.string.cart_promo_hint)
    val focus = LocalFocusManager.current
    val canApply = enabled && code.isNotBlank()
    val apply = { if (canApply) { focus.clearFocus(); onApply() } }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.ConfirmationNumber, null, Modifier.size(22.dp), tint = colors.primary)
                Column(Modifier.weight(1f)) {
                    Text(appText(Res.string.cart_promo_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    BasicTextField(
                        value = code,
                        onValueChange = onCodeChange,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 30.dp).semantics { contentDescription = hint },
                        enabled = enabled,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { apply() }),
                        cursorBrush = SolidColor(colors.primary),
                        decorationBox = { input ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (code.isEmpty()) Text(hint, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                input()
                            }
                        },
                    )
                }
                TextButton(onClick = apply, enabled = canApply, modifier = Modifier.heightIn(min = 48.dp)) {
                    if (applying) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text(appText(Res.string.cart_promo_apply), fontWeight = FontWeight.Bold)
                }
            }
            if (result != null) {
                Text(
                    appText(result.message),
                    modifier = Modifier.padding(start = 32.dp, bottom = 5.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall,
                    color = when (result) {
                        CartPromoCodeResult.Applied -> colors.primary
                        CartPromoCodeResult.Unavailable -> colors.onSurfaceVariant
                        else -> colors.error
                    },
                )
            }
        }
    }
}
