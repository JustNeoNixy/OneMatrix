package io.github.justneonixy.matrixchat

import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents

object MatrixChat : ClientModInitializer {
    override fun onInitializeClient() {
        MatrixChatConfig.preload()
        MatrixCommands.register()

        // Wait until the game (and Chatting) is fully started before touching tabs or the network.
        ClientLifecycleEvents.CLIENT_STARTED.register { MatrixSession.restoreIfLoggedIn() }
        ClientTickEvents.END_CLIENT_TICK.register { MatrixTabs.tick() }
        ClientLifecycleEvents.CLIENT_STOPPING.register { MatrixSession.shutdown() }
    }
}
