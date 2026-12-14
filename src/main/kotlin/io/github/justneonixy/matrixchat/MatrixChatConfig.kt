package io.github.justneonixy.matrixchat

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
 * Shows up in the OneConfig menu (right shift) as "Matrix Chat".
 *
 * The password and recovery key fields are cleared as soon as they have been used,
 * so they never stay in config/oneconfig/.../matrixchat.json.
 */
object MatrixChatConfig : Config("matrixchat.json", null, "Matrix Chat", Category.UTILITY) {

    // ---------------- Account ----------------

    @Info(
        title = "Connect your Matrix account",
        description = "Type your Matrix ID and password, then press Log in. Your server is found automatically. " +
            "Minecraft shows up as a new device named \"Minecraft (Matrix Chat)\" in Element.",
        category = "Account", subcategory = "Log in"
    )
    var loginInfo = ""

    @Text(
        title = "Matrix ID", category = "Account", subcategory = "Log in",
        placeholder = "@you:matrix.org",
        description = "Your full Matrix ID, starting with @"
    )
    var matrixId = ""

    @Text(
        title = "Password", category = "Account", subcategory = "Log in",
        placeholder = "password",
        description = "Only used once to log in, then cleared. Never sent to the Minecraft server."
    )
    var password = ""

    @Text(
        title = "Recovery key (optional)", category = "Account", subcategory = "Log in",
        placeholder = "EsT1 abcd efgh ...",
        description = "Fill this in to verify the new device instantly. Leave it empty to verify from " +
            "Element with emojis instead. Cleared after use."
    )
    var recoveryKey = ""

    @Text(
        title = "Homeserver URL (optional)", category = "Account", subcategory = "Log in",
        placeholder = "leave empty to detect it",
        description = "Only needed if automatic detection fails, e.g. https://matrix.int4.cc"
    )
    var homeserverOverride = ""

    @Button(
        title = "Log in", category = "Account", subcategory = "Log in",
        text = "Log in", description = "Logs in, then verifies the device with your recovery key or via Element."
    )
    fun loginButton() {
        val id = matrixId.trim()
        val pw = password
        val key = recoveryKey
        password = ""
        recoveryKey = ""
        save()
        MatrixSession.login(id, pw, homeserverOverride.trim(), key)
    }

    @Info(
        title = "Unlock encrypted messages (verify this device)",
        description = "Encrypted rooms need this device to be verified. Easiest: press \"Verify with another device\", " +
            "accept the request in Element, and click \"They match\" in the Minecraft chat. " +
            "Or paste your recovery key below and press Verify.",
        category = "Account", subcategory = "Encryption"
    )
    var verifyInfo = ""

    @Button(
        title = "Verify with another device", category = "Account", subcategory = "Encryption",
        text = "Start", description = "Sends a request to Element / your other logged-in devices (emoji check)."
    )
    fun verifyDeviceButton() = MatrixSession.verifyWithOtherDevice()

    @Text(
        title = "Recovery key or passphrase", category = "Account", subcategory = "Encryption",
        placeholder = "EsT1 abcd efgh ...",
        description = "Your Matrix Security Key (or Security Phrase). Cleared right after verifying."
    )
    var recoveryKeyLater = ""

    @Button(
        title = "Verify with recovery key", category = "Account", subcategory = "Encryption",
        text = "Verify", description = "Verify this device using the key above."
    )
    fun verifyButton() {
        val key = recoveryKeyLater
        recoveryKeyLater = ""
        save()
        MatrixSession.verify(key)
    }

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

    // ---------------- Window and notifications (experimental) ----------------

    @Keybind(
        title = "Open Matrix window", category = "Window",
        description = "Opens the Matrix client window. You can also type /mx gui."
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
        description = "Experimental. Adds a Matrix button to OneClient's Social menu (PolyPlus) that switches it to your Matrix rooms."
    )
    var socialIntegration = true

    @Slider(
        title = "Matrix button: distance from left", category = "Window",
        description = "Position of the Matrix button in the Social window, in pixels. Adjust if it overlaps something.",
        min = 0f, max = 600f, step = 4f
    )
    var socialButtonX = 16f

    @Slider(
        title = "Matrix button: distance from bottom", category = "Window",
        description = "Position of the Matrix button in the Social window, in pixels.",
        min = 0f, max = 600f, step = 4f
    )
    var socialButtonY = 120f

    @Slider(
        title = "Main menu button: distance from left", category = "Window",
        description = "Position of the Matrix button on OneClient's main menu Messages panel, in pixels.",
        min = 0f, max = 900f, step = 4f
    )
    var lobbyButtonX = 292f

    @Slider(
        title = "Main menu button: distance from top", category = "Window",
        description = "Position of the Matrix button on OneClient's main menu Messages panel, in pixels.",
        min = 0f, max = 900f, step = 4f
    )
    var lobbyButtonY = 207f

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
