package io.github.justneonixy.matrixchat

import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.SuggestionProvider
//? if >=26.1 {
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal
//?} else {
/*import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal
*///?}
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component

/**
 * `/mx ...` client commands. These never reach the Minecraft server.
 *
 * Players mostly use `open`/`close`/`rooms`; `send` and `reply` are what the tabs use behind the scenes
 * (Chatting puts "/mx send <room> " in front of whatever you type in a Matrix tab).
 */
object MatrixCommands {
    private val allRooms = SuggestionProvider<FabricClientCommandSource> { _, builder ->
        MatrixTabs.allRooms().keys.forEach(builder::suggest)
        builder.buildFuture()
    }

    private val openRooms = SuggestionProvider<FabricClientCommandSource> { _, builder ->
        MatrixTabs.openKeys().forEach(builder::suggest)
        builder.buildFuture()
    }

    fun register() {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                literal("mx")
                    .executes { help(); 1 }
                    .then(literal("help").executes { help(); 1 })
                    .then(literal("rooms").executes { listRooms(); 1 })
                    .then(
                        literal("open").then(
                            argument("room", StringArgumentType.greedyString()).suggests(allRooms)
                                .executes { open(it.str("room")); 1 }
                        )
                    )
                    .then(
                        literal("close").then(
                            argument("room", StringArgumentType.word()).suggests(openRooms)
                                .executes { close(it.str("room")); 1 }
                        )
                    )
                    .then(
                        literal("send").then(
                            argument("room", StringArgumentType.word()).suggests(allRooms).then(
                                argument("message", StringArgumentType.greedyString())
                                    .executes { MatrixSession.send(it.str("room"), it.str("message")); 1 }
                            )
                        )
                    )
                    .then(
                        literal("me").then(
                            argument("room", StringArgumentType.word()).suggests(allRooms).then(
                                argument("action", StringArgumentType.greedyString())
                                    .executes { MatrixSession.send(it.str("room"), it.str("action"), emote = true); 1 }
                            )
                        )
                    )
                    .then(
                        literal("reply").then(
                            argument("message", StringArgumentType.greedyString())
                                .executes { reply(it.str("message")); 1 }
                        )
                    )
                    .then(
                        literal("gui")
                            .executes { MatrixScreen.open(null); 1 }
                            .then(
                                argument("room", StringArgumentType.greedyString()).suggests(allRooms)
                                    .executes { MatrixScreen.open(MatrixTabs.find(it.str("room"))); 1 }
                            )
                    )
                    .then(literal("verify").executes { verify(); 1 })
                    .then(literal("verifymatch").executes { MatrixSession.confirmVerification(true); 1 })
                    .then(literal("verifyno").executes { MatrixSession.confirmVerification(false); 1 })
                    .then(literal("status").executes { MatrixSession.printStatus(); 1 })
                    .then(literal("fixtabs").executes { fixTabs(); 1 })
                    .then(literal("logout").executes { MatrixSession.logout(); 1 })
            )
        }
    }

    private fun CommandContext<FabricClientCommandSource>.str(name: String): String =
        StringArgumentType.getString(this, name)

    private fun help() {
        ChatOut.info("Matrix Chat commands:")
        listOf(
            "/mx gui [room]" to "open the Matrix window (experimental)",
            "/mx rooms" to "list your rooms and DMs (click to open)",
            "/mx open <room | @user:server>" to "open a room/DM as a chat tab",
            "/mx close <room>" to "close its tab",
            "/mx me <room> <action>" to "send an emote (* you waves)",
            "/mx verify" to "verify this login from Element (emoji check) to read encrypted rooms",
            "/mx status" to "who you're logged in as",
            "/mx logout" to "log out",
        ).forEach { (cmd, what) ->
            ChatOut.add(
                Component.literal("  $cmd").withStyle(ChatFormatting.AQUA)
                    .append(Component.literal(" - $what").withStyle(ChatFormatting.GRAY))
            )
        }
        ChatOut.info("Log in and verify in OneConfig (right shift) > Matrix Chat.")
    }

    private fun requireLogin(): Boolean {
        if (MatrixSession.isLoggedIn) return true
        ChatOut.error("Not logged in. Open OneConfig (right shift) > Matrix Chat to connect your account.")
        return false
    }

    private fun listRooms() {
        if (!requireLogin()) return
        val rooms = MatrixTabs.allRooms()
        if (rooms.isEmpty()) return ChatOut.info("No rooms yet (still syncing?).")
        val (dms, groups) = rooms.entries.partition { it.value.isDirect }
        fun section(title: String, list: List<Map.Entry<String, MatrixTabs.RoomRef>>) {
            if (list.isEmpty()) return
            ChatOut.info(title)
            list.sortedBy { it.value.name.lowercase() }.forEach { (key, room) ->
                val line = Component.literal("  ")
                if (MatrixTabs.isOpen(key)) {
                    line.append(ChatOut.button("close", "/mx close $key", "Close this tab", ChatFormatting.GRAY))
                } else {
                    line.append(ChatOut.button("open", "/mx open $key", "Open as a chat tab"))
                }
                line.append(Component.literal(" ${room.name}").withStyle(ChatFormatting.WHITE))
                line.append(Component.literal(" ($key)").withStyle(ChatFormatting.DARK_GRAY))
                ChatOut.add(line)
            }
        }
        section("Direct messages:", dms)
        section("Rooms:", groups)
    }

    private fun open(query: String) {
        if (!requireLogin()) return
        val key = MatrixTabs.find(query) ?: return ChatOut.error("No room or DM matching '$query'. Try /mx rooms")
        MatrixTabs.open(key, select = true)
        if (MatrixTabs.chattingTabsBlocked()) {
            ChatOut.add(
                Component.literal(ChatOut.SYSTEM_PREFIX).withStyle(ChatFormatting.DARK_AQUA)
                    .append(Component.literal("Tab opened, but Chatting hides tabs outside Hypixel. ").withStyle(ChatFormatting.GRAY))
                    .append(ChatOut.button("fix", "/mx fixtabs", "Turn off \"Enable Tabs Only on Hypixel\" in Chatting"))
            )
        }
    }

    private fun close(key: String) {
        if (!MatrixTabs.isOpen(key)) return ChatOut.error("No open tab '$key'.")
        MatrixTabs.close(key)
    }

    private fun reply(message: String) {
        if (!requireLogin()) return
        val key = MatrixTabs.lastActiveKey
            ?: return ChatOut.error("Nobody has messaged you yet. Open a room tab with /mx open <room>.")
        MatrixSession.send(key, message)
    }

    private fun verify() {
        if (!requireLogin()) return
        MatrixSession.verifyWithOtherDevice()
    }

    private fun fixTabs() {
        MatrixTabs.unblockChattingTabs()
        ChatOut.success("Chatting tabs now work on every server.")
    }
}
