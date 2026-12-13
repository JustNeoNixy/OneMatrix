package io.github.justneonixy.matrixchat

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import org.polyfrost.oneconfig.api.notifications.v1.Notifications

/** Everything that writes into the Minecraft chat goes through here, always on the game thread. */
object ChatOut {
    /** Every system line starts with this so Chatting's "MX" tab can catch it too. */
    const val SYSTEM_PREFIX = "[Matrix] "

    fun onGameThread(block: () -> Unit) {
        val mc = Minecraft.getInstance()
        if (mc.isSameThread) block() else mc.execute(block)
    }

    fun add(component: Component) = onGameThread {
        // Goes into the normal chat log. The chat component's addMessage changed shape between versions.
        //? if >=1.21.11 && <26.1 {
        /*Minecraft.getInstance().gui?.chat?.addMessage(component)
        *///?} else {
        Minecraft.getInstance().player?.sendSystemMessage(component)
        //?}
    }

    /** A status line from the mod itself, e.g. "Logged in as ...". */
    fun info(text: String) = add(system().append(Component.literal(text).withStyle(ChatFormatting.GRAY)))

    fun success(text: String) = add(system().append(Component.literal(text).withStyle(ChatFormatting.GREEN)))

    fun error(text: String) = add(system().append(Component.literal(text).withStyle(ChatFormatting.RED)))

    /** Same as [info], but also as a OneConfig toast (useful while the settings menu is open). */
    fun toast(title: String, text: String, isError: Boolean = false) {
        if (isError) error(text) else info(text)
        onGameThread {
            runCatching {
                if (isError) Notifications.error(title, text) else Notifications.success(title, text)
            }
        }
    }

    private fun system(): MutableComponent =
        Component.literal(SYSTEM_PREFIX).withStyle(ChatFormatting.DARK_AQUA)

    /** Small clickable "[label]" button that runs a command when clicked. */
    fun button(label: String, command: String, hover: String, color: ChatFormatting = ChatFormatting.AQUA): MutableComponent =
        Component.literal("[$label]").withStyle { style ->
            //? if >=1.21.5 {
            style.withColor(color)
                .withClickEvent(ClickEvent.RunCommand(command))
                .withHoverEvent(HoverEvent.ShowText(Component.literal(hover)))
            //?} else {
            /*style.withColor(color)
                .withClickEvent(ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover)))
            *///?}
        }

    /**
     * One Matrix message line: `[M:key] Sender: body`.
     * The `[M:key] ` start is what the room's Chatting tab filters on, so it must stay plain text.
     */
    fun message(key: String, sender: String, body: String, emote: Boolean, own: Boolean): Component {
        val line = Component.literal(MatrixTabs.linePrefix(key)).withStyle(ChatFormatting.DARK_AQUA)
        val nameColor = if (own) ChatFormatting.GRAY else ChatFormatting.AQUA
        if (emote) {
            line.append(Component.literal("* $sender $body").withStyle(ChatFormatting.LIGHT_PURPLE))
        } else {
            line.append(Component.literal(sender).withStyle(nameColor))
            line.append(Component.literal(": ").withStyle(ChatFormatting.DARK_GRAY))
            line.append(Component.literal(body).withStyle(ChatFormatting.WHITE))
        }
        return line
    }
}
