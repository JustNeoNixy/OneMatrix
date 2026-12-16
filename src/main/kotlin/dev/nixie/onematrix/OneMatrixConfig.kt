package dev.nixie.onematrix

import org.polyfrost.oneconfig.api.config.v1.Config
import org.polyfrost.oneconfig.api.config.v1.annotations.Button
import org.polyfrost.oneconfig.api.config.v1.annotations.Include
import org.polyfrost.oneconfig.api.config.v1.annotations.Info
import org.polyfrost.oneconfig.api.config.v1.annotations.Keybind
import org.polyfrost.oneconfig.api.config.v1.annotations.RadioButton
import org.polyfrost.oneconfig.api.config.v1.annotations.Slider
import org.polyfrost.oneconfig.api.config.v1.annotations.Switch
import org.polyfrost.oneconfig.api.config.v1.annotations.Text
import org.polyfrost.oneconfig.api.ui.v1.keybind.KeybindHelper

/**
 * Shows up in the OneConfig menu (right shift) as "OneMatrix".
 *
 * No passwords or keys are kept here: login and verification happen in the Matrix tab, which only
 * holds them in memory.
 */
object OneMatrixConfig : Config("onematrix.json", null, "OneMatrix", Category.UTILITY) {

    // ---------------- Account ----------------

    @Info(
        title = "Log in from the Matrix tab",
        description = "Open the Social window (in game or on the main menu) and pick the Matrix tab, or use the " +
            "\"Open Matrix window\" key under Window. Your password is typed there into a hidden field and is never saved " +
            "to a settings file. Verifying this device (for encrypted rooms) is done there too.",
        category = "Account", subcategory = "Log in"
    )
    var loginInfo = ""

    /** Matrix ID of the account that is logged in, to prefill the login form. */
    @Include
    var matrixId = ""

    @Button(
        title = "Connection status", category = "Account", subcategory = "Session",
        text = "Show", description = "Shows who you're logged in as and whether this login is verified."
    )
    fun statusButton() = MatrixSession.printStatus()

    @Button(
        title = "Log out", category = "Account", subcategory = "Session",
        text = "Log out", description = "Log out and delete the local Matrix data (keys, cache) from this PC."
    )
    fun logoutButton() = MatrixSession.logout()

    // ---------------- Tabs ----------------

    @Switch(
        title = "Open tabs for new DMs", category = "Tabs",
        description = "When someone DMs you, a Chatting tab for them opens automatically."
    )
    var autoOpenDmTabs = true

    @Switch(
        title = "Open tabs for group rooms", category = "Tabs",
        description = "Also open a tab automatically when a message arrives in a group room."
    )
    var autoOpenRoomTabs = false

    @Switch(
        title = "\"MX\" tab with all Matrix messages", category = "Tabs",
        description = "Adds a tab showing every Matrix message. Typing there replies to the room that last messaged you."
    )
    var allMatrixTab = true

    @Switch(
        title = "Show unread count on tabs", category = "Tabs",
        description = "Tabs show (3) when they have messages you haven't looked at."
    )
    var unreadCounts = true

    @Switch(
        title = "Remember open tabs", category = "Tabs",
        description = "Reopen the same Matrix tabs next time you start the game."
    )
    var rememberTabs = true

    /** Room IDs of open tabs, separated by spaces. Not shown in the menu. */
    @Include
    var savedTabs = ""

    /** Room IDs marked as favorites, separated by spaces. Not shown in the menu. */
    @Include
    var favoriteRooms = ""

    // ---------------- Window and notifications (experimental) ----------------

    @Keybind(
        title = "Open Matrix window", category = "Window",
        description = "Opens the Matrix client window."
    )
    var openWindowBind = KeybindHelper.builder().action(fun() { MatrixScreen.open(null) }).register()

    @RadioButton(
        title = "Message notifications", category = "Notifications",
        description = "Show a pop-up when a Matrix message arrives. Click it to open the window.",
        options = ["Off", "DMs only", "All messages"],
    )
    var notifyMode = 1

    @Slider(
        title = "Notification time", category = "Notifications",
        description = "How many seconds a message pop-up stays on screen.",
        min = 2f, max = 15f, step = 1f
    )
    var notifySeconds = 6f

    @Switch(
        title = "Notify for the tab you're looking at", category = "Notifications",
        description = "Also show a pop-up for messages in the Matrix chat tab that is currently selected."
    )
    var notifyWhileViewing = false

    @Switch(
        title = "Add Matrix to the PolyPlus Social window", category = "Window",
        description = "Adds a Matrix tab to OneClient's Social windows (in game and on the main menu)."
    )
    var socialIntegration = true

    // ---------------- Chat ----------------

    @Switch(
        title = "Show Matrix messages in chat", category = "Chat",
        description = "Turn off to pause everything without logging out."
    )
    var enabled = true

    /** Set after a successful login so the session is restored on the next game start. */
    @Include
    var loggedIn = false

    init {
        addDependency("autoOpenRoomTabs", "enabled")
        addDependency("autoOpenDmTabs", "enabled")
        addCallback("allMatrixTab") { MatrixTabs.syncAllTab() }
        addCallback("unreadCounts") { MatrixTabs.refreshNames() }
    }
}
