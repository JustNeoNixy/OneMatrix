@file:JvmName("MatrixSocialUi")
@file:OptIn(ExperimentalOneConfigUiApi::class, org.polyfrost.design.ui.ExperimentalDesignUiApi::class)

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
import androidx.compose.ui.unit.dp
import org.polyfrost.design.ui.components.ControlSize
import org.polyfrost.design.ui.components.TabItem
import org.polyfrost.design.ui.components.TabRow
import org.polyfrost.design.ui.components.TabStyle
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

/**
 * Hooks for the optional PolyPlus integration. PolyPlus draws its tabs (Chats / Friends / Groups in
 * the game, All / Direct / Groups on the main menu) with the shared design-ui `TabRow`. A mixin on
 * that function appends a "Matrix" tab to those two rows only; picking it flips [MatrixSocialState]
 * and the LeftPane / DetailPane / SocialPage mixins then swap in our content.
 */
object MatrixSocialState {
    var active by mutableStateOf(false)
    var lobbyActive by mutableStateOf(false)
    var selected by mutableStateOf<String?>(null)
}

/** Value of our extra tab. PolyPlus never sees it: the select callback is wrapped. */
object MatrixTabKey {
    override fun toString() = "Matrix"
}

private const val KIND_NONE = 0
private const val KIND_GAME = 1
private const val KIND_LOBBY = 2

/** What the TabRow mixin saw last, so our own row (shown while Matrix is open) can mimic it. */
private object TabHook {
    var ownRow = false
    var lastKind = KIND_NONE
    var savedTabs: List<*>? = null
    var savedSelect: Function1<Any?, Unit>? = null
    var savedStyle: TabStyle? = null
    var savedSize: ControlSize? = null

    var cacheIn: List<*>? = null
    var cacheOut: List<*>? = null
    var cacheUnread = -1
    var item: TabItem<Any?>? = null
}

private fun enabled() = MatrixChatConfig.socialIntegration && MatrixSession.isLoggedIn

private fun kindOf(value: Any?): Int {
    val name = (value as? Enum<*>)?.declaringJavaClass?.name ?: return KIND_NONE
    if (!name.startsWith("org.polyfrost.polyplus")) return KIND_NONE
    return when {
        name.endsWith("LeftTab") -> KIND_GAME
        name.endsWith("ThreadFilter") -> KIND_LOBBY
        else -> KIND_NONE
    }
}

private fun totalUnread() = MatrixTabs.allRooms().keys.sumOf { MatrixTabs.unread(it) }

private fun matrixItem(): TabItem<Any?> {
    val unread = totalUnread()
    val cached = TabHook.item
    if (cached != null && TabHook.cacheUnread == unread) return cached
    TabHook.cacheUnread = unread
    return TabItem<Any?>(MatrixTabKey, "Matrix", badge = if (unread > 0) unread.toString() else null).also { TabHook.item = it }
}

/** Called by the TabRow mixin: the tab list, with Matrix appended on PolyPlus' two rows. */
fun tabsFor(tabs: List<*>?): List<*>? {
    if (tabs == null) return null
    if (!enabled() || TabHook.ownRow || tabs.isEmpty()) return tabs
    val first = (tabs[0] as? TabItem<*>)?.value
    val kind = kindOf(first)
    if (kind == KIND_NONE) return tabs
    TabHook.lastKind = kind
    TabHook.savedTabs = tabs
    val item = matrixItem()
    if (TabHook.cacheIn === tabs && TabHook.cacheOut?.last() === item) return TabHook.cacheOut!!
    return (tabs + item).also { TabHook.cacheIn = tabs; TabHook.cacheOut = it }
}

/** Called by the mixin: while Matrix is open, our tab is the highlighted one. */
fun selectedFor(selected: Any?): Any? {
    if (!enabled() || TabHook.ownRow) return selected
    return when (kindOf(selected)) {
        KIND_GAME -> if (MatrixSocialState.active) MatrixTabKey else selected
        KIND_LOBBY -> if (MatrixSocialState.lobbyActive) MatrixTabKey else selected
        else -> selected
    }
}

/** Called by the mixin: clicking Matrix opens it, any other tab closes it again. */
fun onSelectFor(original: Function1<Any?, Unit>?): Function1<Any?, Unit>? {
    if (original == null) return null
    if (!enabled() || TabHook.ownRow) return original
    TabHook.savedSelect = original
    return { value ->
        if (value === MatrixTabKey) {
            if (TabHook.lastKind == KIND_LOBBY) MatrixSocialState.lobbyActive = true else MatrixSocialState.active = true
        } else {
            MatrixSocialState.active = false
            MatrixSocialState.lobbyActive = false
            original(value)
        }
    }
}

/** Called by the mixin to remember how PolyPlus styles its row. */
fun noteStyle(style: TabStyle?): TabStyle? {
    if (!TabHook.ownRow && style != null) TabHook.savedStyle = style
    return style
}

fun noteSize(size: ControlSize?): ControlSize? {
    if (!TabHook.ownRow && size != null) TabHook.savedSize = size
    return size
}

/** The same row as PolyPlus', with Matrix highlighted, shown on top of our own pane. */
@Composable
private fun MatrixTabBar(modifier: Modifier = Modifier) {
    val tabs = TabHook.savedTabs ?: return
    val select = TabHook.savedSelect ?: return
    val all = remember(tabs) { tabs.filterIsInstance<TabItem<Any?>>() + matrixItem() }
    TabHook.ownRow = true
    run {
        val style = TabHook.savedStyle
        val size = TabHook.savedSize
        val close = { v: Any? ->
            if (v !== MatrixTabKey) {
                MatrixSocialState.active = false
                MatrixSocialState.lobbyActive = false
                select(v)
            }
        }
        if (style != null && size != null) {
            TabRow(tabs = all, selected = MatrixTabKey as Any?, onSelect = close, modifier = modifier, style = style, size = size)
        } else {
            TabRow(tabs = all, selected = MatrixTabKey as Any?, onSelect = close, modifier = modifier)
        }
    }
    TabHook.ownRow = false
}

/** Called from the mixins to decide whether the Matrix panes replace PolyPlus' own. */
fun isMatrixSocialActive(): Boolean = enabled() && MatrixSocialState.active

@Composable
fun MatrixSocialLeft(modifier: Modifier) {
    val theme = OneConfigTheme.current
    val revision by MatrixTabs.changes.collectAsState()
    val rooms = remember(revision) { sortedRooms() }
    Column(
        modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(theme.spacing.m),
    ) {
        MatrixTabBar()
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
//
// The Messages panel there draws its All / Direct / Groups filters by hand (not with TabRow), so
// the Matrix tab is a chip of our own placed between those chips and the conversation list. While
// it is selected, PolyPlus' own list is replaced by ours and the centre pane shows the chat.

fun isMatrixLobbyActive(): Boolean = enabled() && MatrixSocialState.lobbyActive

private object LobbyHook {
    var list: Any? = null
}

/** PolyPlus' ThreadFilter value we park its own filter on while Matrix is open (hidden unless you're staff). */
private fun setPolyFilter(list: Any, name: String) {
    runCatching {
        val m = list.javaClass.methods.first { it.name == "setChosen" }
        val value = m.parameterTypes[0].enumConstants.first { (it as Enum<*>).name == name }
        m.invoke(list, value)
    }
}

private fun polyFilter(list: Any): String? =
    runCatching { (list.javaClass.methods.first { it.name == "getChosen" }.invoke(list) as Enum<*>).name }.getOrNull()

/** Called at the top of PolyPlus' thread list: adds our chip, or swaps the list. Returns true to replace the list. */
fun lobbyListHook(list: Any?): Boolean {
    if (!enabled() || list == null) return false
    LobbyHook.list = list
    if (MatrixSocialState.lobbyActive && polyFilter(list) != "Special") {
        // PolyPlus' own chip was clicked: leave Matrix mode.
        MatrixSocialState.lobbyActive = false
    }
    return MatrixSocialState.lobbyActive
}

@Composable
fun MatrixLobbyChip() {
    if (!enabled()) return
    val revision by MatrixTabs.changes.collectAsState()
    val unread = remember(revision) { totalUnread() }
    val active = MatrixSocialState.lobbyActive
    TabHook.ownRow = true
    TabRow(
        tabs = listOf(TabItem<Any?>(MatrixTabKey, if (unread > 0) "Matrix ($unread)" else "Matrix")),
        selected = (if (active) MatrixTabKey else null) as Any?,
        onSelect = {
            LobbyHook.list?.let { l -> setPolyFilter(l, "Special") }
            MatrixSocialState.lobbyActive = true
        },
        style = TabStyle.Chips,
    )
    TabHook.ownRow = false
}

/** Our conversation list, drawn where PolyPlus' list would be. */
@Composable
fun MatrixLobbyList(modifier: Modifier) {
    val revision by MatrixTabs.changes.collectAsState()
    val rooms = remember(revision) { sortedRooms() }
    RoomList(
        rooms = rooms,
        selected = MatrixSocialState.selected,
        revision = revision,
        onSelect = { MatrixSocialState.selected = it },
        modifier = modifier,
        framed = false,
    )
}
