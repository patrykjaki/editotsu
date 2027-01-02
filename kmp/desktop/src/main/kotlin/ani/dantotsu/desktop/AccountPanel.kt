package ani.dantotsu.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import coil3.compose.AsyncImage

/**
 * The sidebar avatar, with the phone's ring and badge while Incognito is on
 * (ExpressiveNavPill.applyAvatarAppearance).
 */
@Composable
fun AccountAvatar(picture: String?, incognito: Boolean, size: Dp = 28.dp, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.size(size)) {
        if (picture != null) {
            val ringWidth = if (incognito) 1.5.dp else 1.dp
            val ringColor = if (incognito) colors.tertiary else colors.outlineVariant
            Box(
                Modifier.size(size).clip(CircleShape).border(ringWidth, ringColor, CircleShape).padding(ringWidth),
            ) {
                AsyncImage(picture(picture, 96, 96), null, Modifier.size(size - ringWidth * 2).clip(CircleShape), contentScale = ContentScale.Crop)
            }
            if (incognito) {
                val badgeSize = (size * 0.46f).coerceIn(13.dp, 18.dp)
                Box(
                    Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp)
                        .size(badgeSize).clip(CircleShape)
                        .background(colors.tertiaryContainer)
                        .border(1.dp, colors.surface, CircleShape),
                    Alignment.Center,
                ) {
                    Icon(Icons.Incognito, contentDescription = null, Modifier.size(badgeSize - 4.dp), tint = colors.onTertiaryContainer)
                }
            }
        } else {
            Box(Modifier.size(size).clip(CircleShape).background(if (incognito) colors.tertiaryContainer else colors.surfaceContainerHighest), Alignment.Center) {
                Icon(
                    if (incognito) Icons.Incognito else Icons.Person,
                    contentDescription = null,
                    Modifier.size(size * 0.65f),
                    tint = if (incognito) colors.tertiary else colors.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Inline account tray that expands flush inside the sidebar directly above the account row,
 * with no overhang, no double-glass, and no duplicate account header. Settings stays on the
 * gear button right below, or is in here with [onSettings].
 */
@Composable
fun AccountTray(
    incognito: Boolean,
    rescue: Boolean = false,
    offline: Boolean,
    onToggleIncognito: () -> Unit,
    onToggleRescue: () -> Unit = {},
    onToggleOffline: () -> Unit,
    onProfile: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    onSettings: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val trayModifier = if (LocalMac.current) {
        modifier.fillMaxWidth().clip(shape)
            .background(colors.surfaceContainerHigh.copy(alpha = 0.55f))
            .border(0.5.dp, colors.outlineVariant.copy(alpha = 0.35f), shape)
    } else {
        modifier.fillMaxWidth().clip(shape)
            .background(colors.surfaceContainer)
            .border(1.dp, rim(colors.outlineVariant.copy(alpha = 0.5f)), shape)
    }
    Column(trayModifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 3-up Expressive mode tiles matching phone's IconTile (22dp off -> 14dp on, secondaryContainer when active).
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TrayModeTile(
                icon = Icons.Incognito,
                label = text(R.string.tile_incognito),
                checked = incognito,
                onClick = onToggleIncognito,
                modifier = Modifier.weight(1f),
            )
            TrayModeTile(
                icon = Icons.Mal,
                label = text(R.string.tile_rescue),
                checked = rescue,
                onClick = onToggleRescue,
                modifier = Modifier.weight(1f),
            )
            TrayModeTile(
                icon = Icons.Offline,
                label = text(R.string.tile_offline),
                checked = offline,
                onClick = onToggleOffline,
                modifier = Modifier.weight(1f),
            )
        }

        HorizontalDivider(color = rim(colors.outlineVariant.copy(alpha = 0.45f)))

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TrayActionRow(Icons.Person, text(R.string.profile), onProfile)
            if (onSettings != null) TrayActionRow(Icons.Settings, text(R.string.settings), onSettings)
            TrayActionRow(Icons.Logout, text(R.string.logout), onSignOut)
        }
    }
}

@Composable
private fun TrayModeTile(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (checked) 14.dp else 22.dp, fading())
    val bg by animateColorAsState(if (checked) colors.secondaryContainer else colors.surfaceContainerHighest.copy(alpha = if (LocalMac.current) 0.72f else 1f), fading())
    val fg by animateColorAsState(if (checked) colors.onSecondaryContainer else colors.onSurfaceVariant, fading())
    Column(
        modifier.height(58.dp).clip(RoundedCornerShape(corner)).background(bg)
            .clickable(role = Role.Switch, onClick = onClick).padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, Modifier.size(18.dp), tint = fg)
        Text(label, color = fg, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TrayActionRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
        Text(label, color = colors.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Confirmation sheet before signing out, matching the phone's SettingsDialogFragment. */
@Composable
fun SignOutConfirmSheet(state: AppState) {
    val sheet = rememberSheet { state.confirmingSignOut = false }
    Sheet(sheet, {}, widest = 420.dp) {
        SheetTitle(text(R.string.logout))
        Text(text(R.string.logout_confirm), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        SheetButtons(R.string.logout, true, sheet::leave) {
            state.confirmingSignOut = false
            state.signOut()
        }
    }
}
