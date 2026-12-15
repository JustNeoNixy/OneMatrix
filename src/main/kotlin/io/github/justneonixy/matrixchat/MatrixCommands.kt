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

/**
 * `/mx ...` client commands. These never reach the Minecraft server.
 *
 * Rooms live in the Social window now. What's left: `verify`, `status`, `logout`, and `send`/`reply`/`me`,
 * which the Chatting tabs use behind the scenes (Chatting puts "/mx send <room> " in front of what you type).
 */
object MatrixCommands {
    private val allRooms = SuggestionProvider<FabricClientCommandSource> { _, builder ->
        MatrixTabs.allRooms().keys.forEach(builder::suggest)
        builder.buildFuture()
    }

    fun register() {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                literal("mx")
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

    private fun requireLogin(): Boolean {
        if (MatrixSession.isLoggedIn) return true
        ChatOut.error("Not logged in. Open OneConfig (right shift) > Matrix Chat to connect your account.")
        return false
    }

    private fun reply(message: String) {
        if (!requireLogin()) return
        val key = MatrixTabs.lastActiveKey
            ?: return ChatOut.error("Nobody has messaged you yet. Open the Social window and message someone first.")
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
