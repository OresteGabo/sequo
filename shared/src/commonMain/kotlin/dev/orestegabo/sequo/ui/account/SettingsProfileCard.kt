package dev.orestegabo.sequo.ui.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.auth.AppleIcon
import dev.orestegabo.sequo.feature.auth.GoogleIcon
import dev.orestegabo.sequo.feature.settings.appText
import org.jetbrains.compose.resources.painterResource
import sequo.shared.generated.resources.Res
import sequo.shared.generated.resources.account_guest_title
import sequo.shared.generated.resources.account_provider
import sequo.shared.generated.resources.account_provider_passkey
import sequo.shared.generated.resources.account_provider_sequo
import sequo.shared.generated.resources.account_sign_in_create
import sequo.shared.generated.resources.auth_facebook_icon
import sequo.shared.generated.resources.settings_view_profile

private val NameWhitespace = Regex("""\s+""")

internal enum class AccountProfileProvider {
    Google, Apple, Facebook, Passkey, Sequo;

    companion object {
        // The account API's EMAIL value also represents Sequo's phone-based accounts.
        fun fromBackend(value: String?): AccountProfileProvider? = when (value?.trim()?.uppercase()) {
            "GOOGLE" -> Google
            "APPLE" -> Apple
            "FACEBOOK" -> Facebook
            "PASSKEY" -> Passkey
            "EMAIL" -> Sequo
            else -> null
        }
    }
}

@Composable
internal fun AccountProfileProvider.displayLabel(): String = when (this) {
    AccountProfileProvider.Google -> "Google"
    AccountProfileProvider.Apple -> "Apple"
    AccountProfileProvider.Facebook -> "Facebook"
    AccountProfileProvider.Passkey -> appText(Res.string.account_provider_passkey)
    AccountProfileProvider.Sequo -> appText(Res.string.account_provider_sequo)
}

@Composable
internal fun SettingsProfileCard(
    name: String,
    email: String?,
    provider: AccountProfileProvider?,
    onOpenProfile: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val profileAction = appText(Res.string.settings_view_profile)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .65f)),
    ) {
        Column(Modifier.clickable(onClickLabel = profileAction, role = Role.Button, onClick = onOpenProfile)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(name)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (email != null) {
                        Text(
                            email,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier.size(28.dp).background(colors.surfaceContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (provider != null) {
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = .55f))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        appText(Res.string.account_provider),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    AccountProviderPill(provider)
                }
            }
        }
    }
}

@Composable
internal fun SettingsGuestCard(onSignIn: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .65f)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(name = null)
                Text(
                    appText(Res.string.account_guest_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Button(
                onClick = onSignIn,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(appText(Res.string.account_sign_in_create))
            }
        }
    }
}

@Composable
private fun ProfileAvatar(name: String?) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.size(44.dp).background(colors.primaryContainer, CircleShape).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (name == null) {
            Icon(
                Icons.Filled.PersonOutline,
                contentDescription = null,
                tint = colors.onPrimaryContainer,
                modifier = Modifier.size(22.dp),
            )
        } else {
            val letters = name.split(NameWhitespace).mapNotNull { word -> word.firstOrNull(Char::isLetter) }
            val initials = buildString {
                letters.firstOrNull()?.let { append(it.uppercase()) }
                if (letters.size > 1) append(letters.last().uppercase())
            }.ifEmpty { "S" }
            Text(
                initials,
                color = colors.onPrimaryContainer,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

@Composable
private fun AccountProviderPill(provider: AccountProfileProvider) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = colors.surfaceContainerLow, contentColor = colors.onSurface) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val mark = Modifier.size(14.dp)
            when (provider) {
                AccountProfileProvider.Google -> Icon(GoogleIcon, null, mark, tint = Color.Unspecified)
                AccountProfileProvider.Apple -> Icon(AppleIcon, null, mark)
                AccountProfileProvider.Facebook -> Image(painterResource(Res.drawable.auth_facebook_icon), null, mark)
                AccountProfileProvider.Passkey -> Icon(Icons.Filled.Key, null, mark)
                AccountProfileProvider.Sequo -> Unit
            }
            Text(provider.displayLabel(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
        }
    }
}
