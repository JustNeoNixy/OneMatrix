@file:JvmName("MatrixSocialUi")
@file:OptIn(ExperimentalOneConfigUiApi::class)

package io.github.justneonixy.matrixchat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

/**
 * Hooks for the optional PolyPlus integration. The Java mixins in `mixin/` call into this file:
 * they either add the "Matrix" button to PolyPlus' Social window, or, while Matrix mode is on,
 * replace its left and right panes with ours.
 */
object MatrixSocialState {
    var active by mutableStateOf(false)
    var lobbyActive by mutableStateOf(false)
    var selected by mutableStateOf<String?>(null)
}

/** Called from the mixins to decide whether the Matrix panes replace PolyPlus' own. */
fun isMatrixSocialActive(): Boolean = MatrixChatConfig.socialIntegration && MatrixSocialState.active && MatrixSession.isLoggedIn

/** A small floating button on the Social window that switches it to Matrix mode. */
@Composable
fun MatrixSocialEntry() {
    if (!MatrixChatConfig.socialIntegration || !MatrixSession.isLoggedIn || MatrixSocialState.active) return
    val revision by MatrixTabs.changes.collectAsState()
    val unread = remember(revision) { MatrixTabs.allRooms().keys.sumOf { MatrixTabs.unread(it) } }
    Popup(
        alignment = Alignment.BottomStart,
        offset = IntOffset(MatrixChatConfig.socialButtonX.toInt(), -MatrixChatConfig.socialButtonY.toInt()),
    ) {
        TextButton(
            text = if (unread > 0) "Matrix ($unread)" else "Matrix",
            onClick = { MatrixSocialState.active = true },
        )
    }
}

@Composable
fun MatrixSocialLeft(modifier: Modifier) {
    val theme = OneConfigTheme.current
    val revision by MatrixTabs.changes.collectAsState()
    val rooms = remember(revision) { sortedRooms() }
    Column(
        modifier.padding(start = 8.dp, end = 8.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(theme.spacing.m),
    ) {
        TextButton("Back to Polyfrost chats", onClick = { MatrixSocialState.active = false })
        RoomList(
            rooms = rooms,
            selected = MatrixSocialState.selected,
            revision = revision,
            onSelect = { MatrixSocialState.selected = it },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun MatrixSocialDetail(modifier: Modifier) {
    val key = MatrixSocialState.selected
    val room = key?.let { MatrixTabs.room(it) }
    LaunchedEffect(key) {
        MatrixScreen.openRoomKey = key
        key?.let { MatrixTabs.markRead(it) }
    }
    if (key == null || room == null) {
        EmptyState("Pick a Matrix room or DM on the left.", modifier.fillMaxSize())
    } else {
        RoomView(key, room, modifier.fillMaxSize())
    }
}

// ---------------------------------------------------------------- main menu (OneClient lobby)

fun isMatrixLobbyActive(): Boolean = MatrixChatConfig.socialIntegration && MatrixSocialState.lobbyActive && MatrixSession.isLoggedIn

/** The Matrix button on the main menu's Messages panel, next to the All / Direct / Groups chips. */
@Composable
fun MatrixLobbyEntry() {
    if (!MatrixChatConfig.socialIntegration || !MatrixSession.isLoggedIn || MatrixSocialState.lobbyActive) return
    val revision by MatrixTabs.changes.collectAsState()
    val unread = remember(revision) { MatrixTabs.allRooms().keys.sumOf { MatrixTabs.unread(it) } }
    Popup(
        alignment = Alignment.TopStart,
        offset = IntOffset(MatrixChatConfig.lobbyButtonX.toInt(), MatrixChatConfig.lobbyButtonY.toInt()),
    ) {
        TextButton(
            text = if (unread > 0) "Matrix ($unread)" else "Matrix",
            onClick = { MatrixSocialState.lobbyActive = true },
        )
    }
}

/** Replaces the whole Messages page while Matrix mode is on. */
@Composable
fun MatrixLobbyPage(onBack: () -> Unit) {
    val theme = OneConfigTheme.current
    val revision by MatrixTabs.changes.collectAsState()
    val rooms = remember(revision) { sortedRooms() }
    Row(
        Modifier.fillMaxSize().padding(start = 36.dp, end = 36.dp, top = 88.dp, bottom = 72.dp),
        horizontalArrangement = Arrangement.spacedBy(theme.spacing.l),
    ) {
        Column(Modifier.width(380.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(theme.spacing.m)) {
            Row(horizontalArrangement = Arrangement.spacedBy(theme.spacing.m)) {
                TextButton("Polyfrost messages", onClick = { MatrixSocialState.lobbyActive = false })
                TextButton("Back", onClick = { MatrixSocialState.lobbyActive = false; onBack() })
            }
            RoomList(
                rooms = rooms,
                selected = MatrixSocialState.selected,
                revision = revision,
                onSelect = { MatrixSocialState.selected = it },
                modifier = Modifier.weight(1f),
            )
        }
        MatrixSocialDetail(Modifier.weight(1f).fillMaxHeight())
    }
}
