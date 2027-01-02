package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.settings.AppMode

val SIDEBAR_WIDTH = 220.dp
private val SIDEBAR_GAP = 2.dp
private val WINDOW_BUTTONS = 44.dp

@Composable
fun Sidebar(state: AppState) = Column(
    // Floating glass is Apple's. Elsewhere the sidebar is a part of the window, below its title bar.
    (if (LocalMac.current) Modifier.padding(8.dp).width(SIDEBAR_WIDTH - 16.dp).fillMaxHeight()
        .floating(RoundedCornerShape(18.dp))
        .padding(start = 10.dp, end = 10.dp, top = WINDOW_BUTTONS, bottom = 10.dp)
    else Modifier.width(SIDEBAR_WIDTH).fillMaxHeight().background(MaterialTheme.colorScheme.surface).padding(8.dp))
        .selectableGroup(),
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    // Scrollable so even in the smallest window with all rows and the account tray open, nothing overlaps or clips.
    Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TabRows(state, 36.dp, SIDEBAR_GAP) { tab ->
                val chosen = state.tab == tab && !state.onOwnProfile
                val colors = MaterialTheme.colorScheme
                val back by animateColorAsState(colors.onSurface.copy(alpha = if (chosen) 0.12f else 0f), fading())
                Row(
                    Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(10.dp))
                        .background(back)
                        .selectable(chosen, role = Role.Tab) {
                            state.accountTrayOpen = false
                            state.select(tab)
                        }
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(tab.icon, contentDescription = null, Modifier.size(20.dp), tint = colors.primary)
                    Text(text(tab.label), Modifier.weight(1f), color = colors.onSurface, style = MaterialTheme.typography.bodyMedium)
                    if (tab == Tab.ALERTS && state.shownUnread > 0) Text("${state.shownUnread}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    val account = state.account
    val calm = LocalCalm.current
    AnimatedVisibility(
        visible = state.accountTrayOpen && account != null,
        enter = expandVertically(if (calm) snap() else moving(), expandFrom = Alignment.Bottom) + fadeIn(fading()),
        exit = shrinkVertically(if (calm) snap() else moving(), shrinkTowards = Alignment.Bottom) + fadeOut(fading()),
    ) {
        AccountTray(
            incognito = state.incognito,
            rescue = state.rescueMode,
            offline = state.offlineMode,
            onToggleIncognito = { state.toggleMode(AppMode.INCOGNITO) },
            onToggleRescue = { state.toggleMode(AppMode.RESCUE) },
            onToggleOffline = { state.toggleMode(AppMode.OFFLINE) },
            onProfile = {
                state.accountTrayOpen = false
                state.openOwnProfile()
            },
            onSignOut = {
                state.accountTrayOpen = false
                state.confirmingSignOut = true
            },
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
        )
    }
    val active = state.onOwnProfile || (state.accountTrayOpen && account != null)
    val back by animateColorAsState(MaterialTheme.colorScheme.onSurface.copy(alpha = if (active) 0.12f else 0f), fading())
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp)).background(back)
                .clickable(role = Role.Button) {
                    if (account == null) state.signIn() else state.accountTrayOpen = !state.accountTrayOpen
                }
                .padding(horizontal = 8.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            AccountAvatar(account?.picture, state.incognito, size = 28.dp)
            Text(account?.name ?: text(R.string.account_login), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button) {
            state.accountTrayOpen = false
            state.openSettings()
        }, Alignment.Center) {
            Icon(Icons.Settings, text(R.string.settings), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The sidebar's pages where the app draws them: pulled to another place, or out of the sidebar. */
@Composable
fun TabRows(state: AppState, height: Dp, gap: Dp, space: (Int) -> Dp = { 0.dp }, row: @Composable (Tab) -> Unit) {
    // While one is pulled, only what is seen changes.
    var order by remember(state.tabs) { mutableStateOf(state.tabs) }
    PulledRows(
        order, height + gap, space = space,
        out = { tab -> (tab != Tab.HOME).also { if (it) order -= tab } },
        move = { tab, to -> order = order.toMutableList().apply { remove(tab); add(to, tab) }; true },
        settled = { if (order != state.tabs) state.arrange(order) },
    ) { tab, held ->
        val lifted = if (held) Modifier.shadow(8.dp, controlShape).background(MaterialTheme.colorScheme.surfaceContainerHighest, controlShape) else Modifier
        TabMenu(tab, state) { Box(Modifier.padding(bottom = gap).then(lifted)) { row(tab) } }
    }
}

@Composable
fun BackButton(state: AppState) = Box(
    Modifier.padding(start = pageStart, top = 12.dp).size(36.dp).floating()
        .clickable(role = Role.Button) { state.back() },
    Alignment.Center,
) { Icon(Icons.Back, contentDescription = text(R.string.back), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface) }
