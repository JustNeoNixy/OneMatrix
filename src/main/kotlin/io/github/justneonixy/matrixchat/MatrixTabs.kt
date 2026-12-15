package io.github.justneonixy.matrixchat

import org.polyfrost.chatting.chat.ChatTab
import org.polyfrost.chatting.chat.ChatTabs
import kotlinx.coroutines.flow.MutableStateFlow
import org.polyfrost.chatting.config.ChattingConfig

/**
 * Turns Matrix rooms into Chatting tabs at runtime.
 *
 * Chatting keeps its tabs in a plain public list ([ChatTabs.tabs]), so we can add/remove our own
 * [ChatTab] objects there without any mixins. A room's tab:
 *  - shows chat lines starting with "[M:key] " (see [ChatOut.message])
 *  - has the prefix "/mx send key ", so whatever you type in that tab goes to the room.
 *
 * Everything in here must run on the game thread.
 */
object MatrixTabs {
    data class RoomRef(val roomId: String, val name: String, val isDirect: Boolean, val avatarUrl: String? = null)

    private const val ALL_TAB_NAME = "MX"
    private const val MAX_NAME = 14

    /** key -> room. Keys are short, unique, command-safe names like "friend" or "minecraft-2". */
    private val rooms = linkedMapOf<String, RoomRef>()
    private val keyByRoomId = hashMapOf<String, String>()

    private val openTabs = linkedMapOf<String, ChatTab>()
    private val unread = hashMapOf<String, Int>()
    private var allTab: ChatTab? = null

    /** The room that last sent a message, used by the "MX" tab and `/mx reply`. */
    var lastActiveKey: String? = null
        private set

    /** Bumped whenever rooms, tabs or unread counts change, so the Matrix window knows to redraw. */
    val changes = MutableStateFlow(0)

    private fun changed() {
        changes.value++
    }

    fun unread(key: String): Int = unread[key] ?: 0

    /** Last message seen per room (text, time), shown under the room name in the lists. */
    private val previews = hashMapOf<String, Pair<String, Long>>()

    fun isFavorite(key: String): Boolean {
        val id = rooms[key]?.roomId ?: return false
        return id in MatrixChatConfig.favoriteRooms.split(' ')
    }

    fun toggleFavorite(key: String) {
        val id = rooms[key]?.roomId ?: return
        val set = MatrixChatConfig.favoriteRooms.split(' ').filter { it.isNotBlank() }.toMutableList()
        if (!set.remove(id)) set.add(id)
        MatrixChatConfig.favoriteRooms = set.joinToString(" ")
        MatrixChatConfig.save()
        changed()
    }

    fun preview(key: String): Pair<String, Long>? = previews[key]

    fun setPreview(key: String, text: String, time: Long) {
        previews[key] = text to time
    }

    fun markRead(key: String) {
        if ((unread[key] ?: 0) == 0) return
        unread[key] = 0
        refreshName(key)
        changed()
    }

    /** True if the chat tab of this room is the one you're looking at. */
    fun isViewing(key: String): Boolean = openTabs[key]?.let { ChatTabs.isSelected(it) } ?: false

    fun linePrefix(key: String) = "[M:$key] "

    // ------------------------------------------------------------------ rooms

    /** Called with the full room list after each sync that changed it. */
    fun updateRooms(list: List<RoomRef>) {
        val known = list.map { it.roomId }.toSet()
        // forget rooms we left
        keyByRoomId.keys.filter { it !in known }.forEach { roomId ->
            keyByRoomId.remove(roomId)?.let { key ->
                close(key)
                rooms.remove(key)
            }
        }
        for (room in list) {
            val existing = keyByRoomId[room.roomId]
            if (existing != null) {
                val old = rooms[existing]
                rooms[existing] = room
                if (old?.name != room.name) refreshName(existing)
            } else {
                val key = uniqueKey(slug(room.name))
                rooms[key] = room
                keyByRoomId[room.roomId] = key
            }
        }
        changed()
    }

    fun keyFor(roomId: String): String? = keyByRoomId[roomId]

    /** Registers a single room right away (e.g. a brand-new DM whose first message beat the room list). */
    fun ensureRoom(room: RoomRef): String =
        keyByRoomId[room.roomId] ?: uniqueKey(slug(room.name)).also { key ->
            rooms[key] = room
            keyByRoomId[room.roomId] = key
        }

    fun room(key: String): RoomRef? = rooms[key]

    fun allRooms(): Map<String, RoomRef> = rooms

    fun openKeys(): Set<String> = openTabs.keys

    /** Finds a room by key, exact name, room ID or (for DMs) the other user's ID. */
    fun find(query: String): String? {
        val q = query.trim()
        if (q in rooms) return q
        keyByRoomId[q]?.let { return it }
        rooms.entries.firstOrNull { it.value.name.equals(q, ignoreCase = true) }?.let { return it.key }
        return MatrixSession.dmKeyForUser(q)
    }

    private fun slug(name: String): String {
        val s = name.lowercase()
            .replace(Regex("[^a-z0-9_.+-]+"), "-")
            .trim('-')
            .take(16)
        return s.ifEmpty { "room" }
    }

    private fun uniqueKey(base: String): String {
        if (base !in rooms) return base
        var i = 2
        while ("$base-$i" in rooms) i++
        return "$base-$i"
    }

    // ------------------------------------------------------------------ tabs

    fun isOpen(key: String) = key in openTabs

    /** Opens (or just selects, if [select]) the tab for a room. */
    fun open(key: String, select: Boolean) {
        if (rooms[key] == null) return
        val tab = openTabs.getOrPut(key) {
            makeTab(key).also { ChatTabs.tabs.add(it); saveOpenTabs(); changed() }
        }
        if (select) {
            unread[key] = 0
            refreshName(key)
            ChatTabs.click(openTabs[key] ?: tab, false)
        }
    }

    fun close(key: String) {
        val tab = openTabs.remove(key) ?: return
        unread.remove(key)
        val wasSelected = ChatTabs.isSelected(tab)
        ChatTabs.tabs.remove(tab)
        ChatTabs.currentTabs.remove(tab)
        if (wasSelected && ChatTabs.currentTabs.isEmpty() && ChatTabs.tabs.isNotEmpty()) {
            ChatTabs.currentTabs.add(ChatTabs.tabs[0])
        }
        ChatTabs.refresh()
        saveOpenTabs()
        changed()
    }

    fun closeAll() {
        openTabs.keys.toList().forEach(::close)
        allTab?.let { removeTab(it) }
        allTab = null
    }

    /** Called for every incoming message, to auto-open tabs and count unread messages. */
    fun onMessage(key: String, own: Boolean) {
        val room = rooms[key] ?: return
        if (!own) lastActiveKey = key
        if (!isOpen(key)) {
            val auto = if (room.isDirect) MatrixChatConfig.autoOpenDmTabs else MatrixChatConfig.autoOpenRoomTabs
            if (!auto) return
            open(key, select = false)
        }
        val tab = openTabs[key] ?: return
        if (!own && !ChatTabs.isSelected(tab)) {
            unread[key] = (unread[key] ?: 0) + 1
            refreshName(key)
        }
        changed()
    }

    /** Run every client tick: looking at a tab marks it as read. */
    fun tick() {
        for ((key, tab) in openTabs.entries.toList()) {
            if ((unread[key] ?: 0) > 0 && ChatTabs.isSelected(tab)) {
                unread[key] = 0
                refreshName(key)
                changed()
            }
        }
    }

    fun refreshNames() = openTabs.keys.toList().forEach(::refreshName)

    /** Re-adds/removes the "MX" tab to match the setting. */
    fun syncAllTab() {
        val want = MatrixChatConfig.allMatrixTab && MatrixSession.isLoggedIn
        val tab = allTab
        if (want && tab == null) {
            allTab = newTab(
                name = ALL_TAB_NAME,
                startsWith = listOf("[M:", ChatOut.SYSTEM_PREFIX),
                prefix = "/mx reply ",
            ).also { ChatTabs.tabs.add(it) }
        } else if (!want && tab != null) {
            removeTab(tab)
            allTab = null
        }
    }

    /** Reopens the tabs from last time. */
    fun restoreSavedTabs() {
        if (!MatrixChatConfig.rememberTabs) return
        MatrixChatConfig.savedTabs.split(' ').filter { it.isNotBlank() }.forEach { roomId ->
            keyByRoomId[roomId]?.let { open(it, select = false) }
        }
    }

    private fun saveOpenTabs() {
        if (!MatrixChatConfig.rememberTabs) return
        MatrixChatConfig.savedTabs = openTabs.keys.mapNotNull { rooms[it]?.roomId }.joinToString(" ")
        MatrixChatConfig.save()
    }

    /** Chatting's ChatTab is immutable, so "renaming" means swapping in a new object at the same spot. */
    private fun refreshName(key: String) {
        val old = openTabs[key] ?: return
        val fresh = makeTab(key)
        if (fresh.name == old.name) return
        val i = ChatTabs.tabs.indexOf(old)
        if (i >= 0) ChatTabs.tabs[i] = fresh else ChatTabs.tabs.add(fresh)
        val j = ChatTabs.currentTabs.indexOf(old)
        if (j >= 0) ChatTabs.currentTabs[j] = fresh
        openTabs[key] = fresh
    }

    private fun removeTab(tab: ChatTab) {
        ChatTabs.tabs.remove(tab)
        if (ChatTabs.currentTabs.remove(tab) && ChatTabs.currentTabs.isEmpty() && ChatTabs.tabs.isNotEmpty()) {
            ChatTabs.currentTabs.add(ChatTabs.tabs[0])
        }
        ChatTabs.refresh()
    }

    private fun makeTab(key: String): ChatTab {
        val room = rooms.getValue(key)
        var name = (if (room.isDirect) "@" else "#") + room.name
        if (name.length > MAX_NAME) name = name.take(MAX_NAME - 1) + "…"
        val count = unread[key] ?: 0
        if (MatrixChatConfig.unreadCounts && count > 0) name += " ($count)"
        return newTab(name = name, startsWith = listOf(linePrefix(key)), prefix = "/mx send $key ")
    }

    private fun newTab(name: String, startsWith: List<String>, prefix: String) = ChatTab(
        enabled = true,
        name = name,
        unformatted = true,
        lowercase = false,
        startsWith = startsWith,
        contains = null,
        endsWith = null,
        equals = null,
        uncompiledRegex = null,
        ignoreStartsWith = null,
        ignoreContains = null,
        ignoreEndsWith = null,
        ignoreEquals = null,
        uncompiledIgnoreRegex = null,
        color = ChatTab.COLOR,
        hoveredColor = ChatTab.HOVERED_COLOR,
        selectedColor = ChatTab.SELECTED_COLOR,
        prefix = prefix,
    ).apply { initialize() }

    // ------------------------------------------------------------------ Chatting settings

    /** Chatting only shows tabs on Hypixel by default. */
    fun chattingTabsBlocked(): Boolean = ChattingConfig.hypixelOnlyChatTabs || !ChattingConfig.modEnabled

    fun unblockChattingTabs() {
        ChattingConfig.hypixelOnlyChatTabs = false
        ChattingConfig.save()
        ChatTabs.refresh()
    }
}
