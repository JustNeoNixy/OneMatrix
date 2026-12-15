@file:OptIn(ExperimentalOneConfigUiApi::class)

package io.github.justneonixy.matrixchat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.CenteredPanel
import org.polyfrost.oneconfig.api.ui.v1.components.CenteredPanelSurface
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.MasterDetailLayout
import org.polyfrost.oneconfig.api.ui.v1.components.PanelHeader
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.SectionHeader
import org.polyfrost.oneconfig.api.ui.v1.components.SelectionDefaults
import org.polyfrost.oneconfig.api.ui.v1.components.SurfaceKind
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.TextField
import org.polyfrost.oneconfig.api.ui.v1.components.selectableRow
import org.polyfrost.oneconfig.api.ui.v1.components.themedSurface
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigComposeScreen
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigScreens
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import java.text.SimpleDateFormat
import java.util.Date

/** One message in the window. */
data class ChatLine(
    val id: String,
    val sender: String,
    val body: String,
    val time: Long,
    val own: Boolean,
    val emote: Boolean,
    val avatar: String? = null,
    val attachment: Attachment? = null,
)

/** A file or image that came with a message. */
data class Attachment(
    val kind: String,
    val name: String,
    val url: String?,
    val file: de.connect2x.trixnity.core.model.events.m.room.EncryptedFile?,
)

private val PANEL_WIDTH = 1040.dp
private val PANEL_MAX_HEIGHT = 680.dp

/**
 * Experimental: a Matrix client window inside Minecraft. Room list on the left, messages and the
 * input box on the right. Open it with the keybind from the settings.
 */
class MatrixScreen(initialRoomKey: String?) : OneConfigComposeScreen() {
    private val startRoom = initialRoomKey

    override fun onClosed() {
        openRoomKey = null
        super.onClosed()
    }

    @Composable
    override fun Content() {
        MatrixWindow(startRoom, onClose = ::dismiss)
    }

    companion object {
        /** The room the window currently shows, so notifications for it can be skipped. */
        @Volatile
        var openRoomKey: String? = null

        fun open(roomKey: String?) {
            if (!MatrixSession.isLoggedIn) {
                ChatOut.error("Not logged in. Open OneConfig > Matrix Chat to connect your account.")
                return
            }
            ChatOut.onGameThread { OneConfigScreens.display(MatrixScreen(roomKey)) }
        }
    }
}

private val timeFormat = SimpleDateFormat("HH:mm")

@Composable
private fun MatrixWindow(startRoom: String?, onClose: () -> Unit) {
    val theme = OneConfigTheme.current
    // Re-read the room list whenever rooms/tabs/unread counts change.
    val revision by MatrixTabs.changes.collectAsState()
    var selected by remember { mutableStateOf(startRoom) }
    LaunchedEffect(selected) {
        MatrixScreen.openRoomKey = selected
        selected?.let { MatrixTabs.markRead(it) }
    }

    val rooms = remember(revision) { sortedRooms() }

    Box(Modifier.fillMaxSize()) {
        CenteredPanel(
            width = PANEL_WIDTH,
            scrollable = false,
            maxHeight = PANEL_MAX_HEIGHT,
            surface = CenteredPanelSurface.Sidebar,
        ) {
            PanelHeader(
                "Matrix",
                subtitle = "Experimental client window",
                onClose = onClose,
            )
            MasterDetailLayout(
                list = {
                    RoomList(rooms, selected, revision, onSelect = { selected = it }, modifier = Modifier.fillMaxSize())
                },
                detail = {
                    val key = selected
                    val room = key?.let { MatrixTabs.room(it) }
                    if (key == null || room == null) {
                        Box(Modifier.fillMaxSize().themedSurface(SurfaceKind.Card)) {
                            EmptyState("Pick a room or DM on the left.", Modifier.fillMaxSize())
                        }
                    } else {
                        RoomView(key, room, Modifier.fillMaxSize())
                    }
                },
                modifier = Modifier.weight(1f),
                listWidth = 300.dp,
                stackBelow = 700.dp,
            )
        }
    }
}

@Composable
internal fun RoomList(
    rooms: List<Pair<String, MatrixTabs.RoomRef>>,
    selected: String?,
    revision: Int,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    framed: Boolean = true,
) {
    val theme = OneConfigTheme.current
    Column(
        modifier = if (framed) modifier.themedSurface(SurfaceKind.Card).padding(theme.spacing.l) else modifier,
        verticalArrangement = Arrangement.spacedBy(theme.spacing.m),
    ) {
        if (framed) SectionHeader("Messages", eyebrow = false, count = rooms.size)
        if (rooms.isEmpty()) {
            EmptyState("No rooms yet.", Modifier.fillMaxSize())
            return@Column
        }
        val listState = rememberLazyListState()
        ScrollContainer(listState, Modifier.fillMaxSize(), scrollbar = false) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(theme.spacing.s),
            ) {
                items(rooms, key = { it.first }) { (key, room) ->
                    val isSelected = key == selected
                    val unread = MatrixTabs.unread(key)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableRow(isSelected, { onSelect(key) }, room.name)
                            .padding(theme.spacing.m),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(theme.spacing.m),
                    ) {
                        Avatar(room.avatarUrl, room.name, 40.dp)
                        val preview = MatrixTabs.preview(key)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    room.name,
                                    Modifier.weight(1f),
                                    color = SelectionDefaults.itemContentColor(isSelected),
                                    style = OneConfigTheme.typography.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (preview != null) {
                                    Text(
                                        timeFormat.format(Date(preview.second)),
                                        color = theme.textColorSecondary,
                                        style = OneConfigTheme.typography.small,
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    (if (MatrixTabs.isFavorite(key)) "Favorite - " else "") +
                                        (preview?.first ?: if (room.isDirect) "Direct message" else "Room"),
                                    Modifier.weight(1f),
                                    color = theme.textColorSecondary,
                                    style = OneConfigTheme.typography.small,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (unread > 0) {
                                    Text(
                                        unread.toString(),
                                        color = theme.textColor,
                                        style = OneConfigTheme.typography.small,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RoomView(key: String, room: MatrixTabs.RoomRef, modifier: Modifier = Modifier) {
    val theme = OneConfigTheme.current
    val revision by MatrixTabs.changes.collectAsState()
    val favorite = remember(revision, key) { MatrixTabs.isFavorite(key) }
    val lines by remember(room.roomId) { MatrixSession.timeline(room.roomId) }.collectAsState()
    var draft by remember(key) { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Anything that arrives while this room is open counts as read.
    LaunchedEffect(lines.size) { MatrixTabs.markRead(key) }

    fun send() {
        val text = draft.trim()
        if (text.isEmpty()) return
        MatrixSession.send(key, text)
        draft = ""
    }

    Column(
        modifier = modifier.themedSurface(SurfaceKind.Card).padding(theme.spacing.l),
        verticalArrangement = Arrangement.spacedBy(theme.spacing.m),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(theme.spacing.m)) {
            Avatar(room.avatarUrl, room.name, 36.dp)
            Column {
                Text(room.name, color = theme.textColor, style = OneConfigTheme.typography.label, maxLines = 1)
                Text(if (room.isDirect) "Direct message" else "Room", color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
            }
            Box(Modifier.weight(1f))
            TextButton(if (favorite) "Unfavorite" else "Favorite", onClick = { MatrixTabs.toggleFavorite(key) })
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (lines.isEmpty()) {
                EmptyState("No messages loaded yet.", Modifier.fillMaxSize())
            } else {
                ScrollContainer(listState, Modifier.fillMaxSize(), scrollbar = false) {
                    // reverseLayout keeps the newest message at the bottom without any scrollTo calls
                    // (scrolling from a LaunchedEffect collides with PolyPlus' Compose frame loop).
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        reverseLayout = true,
                        verticalArrangement = Arrangement.spacedBy(theme.spacing.m),
                    ) {
                        items(lines.asReversed(), key = { it.id }) { line -> MessageRow(line) }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(theme.spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                onSubmit = ::send,
                placeholder = "Message ${room.name}",
                label = "Message",
                hidePlaceholderWhenFocused = true,
            )
            TextButton("Paste image", onClick = { MatrixSession.sendClipboardImage(key) })
            TextButton("Screenshot", onClick = { MatrixSession.sendLatestScreenshot(key) })
            TextButton("Send", onClick = ::send, style = ControlStyle.Primary)
        }
    }
}

@Composable
private fun MessageRow(line: ChatLine) {
    val theme = OneConfigTheme.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = theme.spacing.s),
        horizontalArrangement = Arrangement.spacedBy(theme.spacing.m),
    ) {
        Avatar(line.avatar, line.sender, 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(theme.spacing.s), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    line.sender,
                    color = if (line.own) theme.textColorSecondary else theme.textColor,
                    style = OneConfigTheme.typography.label,
                    maxLines = 1,
                )
                Text(
                    timeFormat.format(Date(line.time)),
                    color = theme.textColorSecondary,
                    style = OneConfigTheme.typography.small,
                )
            }
            val att = line.attachment
            if (att != null) {
                AttachmentView(att, line.body)
            } else {
                Text(
                    if (line.emote) "* ${line.sender} ${line.body}" else line.body,
                    Modifier.fillMaxWidth(),
                    color = theme.textColor,
                    style = OneConfigTheme.typography.body,
                )
            }
        }
    }
}

internal fun sortedRooms(): List<Pair<String, MatrixTabs.RoomRef>> =
    MatrixTabs.allRooms().entries
        .sortedWith(
            compareByDescending<Map.Entry<String, MatrixTabs.RoomRef>> { MatrixTabs.isFavorite(it.key) }
                .thenByDescending { MatrixTabs.unread(it.key) }
                .thenBy { it.value.name.lowercase() }
        )
        .map { it.key to it.value }
