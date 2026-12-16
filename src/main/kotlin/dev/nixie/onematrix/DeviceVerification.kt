package dev.nixie.onematrix

import de.connect2x.trixnity.client.MatrixClient
import de.connect2x.trixnity.client.verification
import de.connect2x.trixnity.client.verification.ActiveDeviceVerification
import de.connect2x.trixnity.client.verification.ActiveSasVerificationMethod
import de.connect2x.trixnity.client.verification.ActiveSasVerificationState
import de.connect2x.trixnity.client.verification.ActiveVerificationState
import de.connect2x.trixnity.core.model.events.m.key.verification.VerificationMethod
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component

/**
 * Verifies this Minecraft login from another logged-in device (Element, etc.) by comparing emojis/numbers,
 * the same flow Element calls "Verify with another device".
 *
 * Flow: we send a request, you accept it in Element, we show the emojis here, you click
 * [They match] here and confirm in Element. After that this login is trusted and can read encrypted rooms.
 */
object DeviceVerification {
    /** What the Matrix tab shows during a verification. */
    sealed interface Ui {
        data object Idle : Ui
        data class Waiting(val text: String) : Ui
        data class Compare(val emojis: List<Pair<String, String>>, val numbers: List<Int>) : Ui
        data object Done : Ui
        data class Cancelled(val reason: String) : Ui
    }

    private val _ui = MutableStateFlow<Ui>(Ui.Idle)
    val ui: StateFlow<Ui> = _ui

    fun dismiss() {
        _ui.value = Ui.Idle
    }

    /** Names of the 64 verification emojis, in the order the Matrix spec numbers them. */
    private val emojiNames = listOf(
        "Dog", "Cat", "Lion", "Horse", "Unicorn", "Pig", "Elephant", "Rabbit", "Panda", "Rooster", "Penguin",
        "Turtle", "Fish", "Octopus", "Butterfly", "Flower", "Tree", "Cactus", "Mushroom", "Globe", "Moon", "Cloud",
        "Fire", "Banana", "Apple", "Strawberry", "Corn", "Pizza", "Cake", "Heart", "Smiley", "Robot", "Hat",
        "Glasses", "Spanner", "Santa", "Thumbs up", "Umbrella", "Hourglass", "Clock", "Gift", "Light bulb", "Book",
        "Pencil", "Paperclip", "Scissors", "Lock", "Key", "Hammer", "Telephone", "Flag", "Train", "Bicycle",
        "Aeroplane", "Rocket", "Trophy", "Ball", "Guitar", "Trumpet", "Bell", "Anchor", "Headphones", "Folder", "Pin",
    )

    @Volatile
    private var comparison: ActiveSasVerificationState.ComparisonByUser? = null

    /** Follows one verification until it is done or cancelled. [weRequested]: we sent the request. */
    suspend fun run(verification: ActiveDeviceVerification, weRequested: Boolean) {
        verification.state.collectLatest { state ->
            when (state) {
                is ActiveVerificationState.OwnRequest -> {
                    _ui.value = Ui.Waiting("Request sent. Open Element (or another app you're logged in with) and accept it.")
                    ChatOut.info("Request sent. Open Element (or another app you're logged in with) and accept it.")
                }

                is ActiveVerificationState.TheirRequest -> {
                    _ui.value = Ui.Waiting("Another device of yours wants to verify this login. Accepting...")
                    ChatOut.info("Another device of yours wants to verify this Minecraft login. Accepting...")
                    state.ready()
                }

                is ActiveVerificationState.Ready ->
                    if (weRequested && VerificationMethod.Sas in state.methods) state.start(VerificationMethod.Sas)

                is ActiveVerificationState.Start ->
                    (state.method as? ActiveSasVerificationMethod)?.let { watchSas(it) }

                is ActiveVerificationState.Done -> {
                    comparison = null
                    _ui.value = Ui.Done
                    ChatOut.toast("OneMatrix", "Verified! Encrypted rooms will now decrypt.")
                }

                is ActiveVerificationState.Cancel -> {
                    comparison = null
                    _ui.value = Ui.Cancelled(state.content.reason)
                    ChatOut.toast("OneMatrix", "Verification cancelled: ${state.content.reason}", isError = true)
                }

                else -> {}
            }
        }
    }

    /** Accepts verification requests that another of your devices starts (e.g. from Element's session list). */
    suspend fun watchIncoming(client: MatrixClient) {
        client.verification.activeDeviceVerification.collectLatest { v ->
            if (v != null && v.state.value is ActiveVerificationState.TheirRequest) run(v, weRequested = false)
        }
    }

    private suspend fun watchSas(method: ActiveSasVerificationMethod) {
        method.state.collectLatest { state ->
            when (state) {
                is ActiveSasVerificationState.TheirSasStart -> state.accept()
                is ActiveSasVerificationState.ComparisonByUser -> {
                    comparison = state
                    showComparison(state)
                }
                else -> {}
            }
        }
    }

    private fun showComparison(c: ActiveSasVerificationState.ComparisonByUser) {
        _ui.value = Ui.Compare(
            emojis = c.emojis.map { (index, emoji) -> emoji to (emojiNames.getOrNull(index) ?: "") },
            numbers = c.decimal,
        )
        ChatOut.info("Check that your other device shows the SAME emojis (or numbers):")
        // Minecraft's font may not draw every emoji, so the numbers are shown too. Either one works.
        ChatOut.add(
            Component.literal("  ").append(
                Component.literal(c.emojis.joinToString("  ") { it.second }).withStyle(ChatFormatting.YELLOW)
            )
        )
        ChatOut.add(
            Component.literal("  ").append(
                Component.literal(c.decimal.joinToString(" - ")).withStyle(ChatFormatting.GOLD)
            )
        )
        ChatOut.add(
            Component.literal("  ")
                .append(ChatOut.button("They match", "/mx verifymatch", "Click only if both devices show the same", ChatFormatting.GREEN))
                .append(Component.literal(" "))
                .append(ChatOut.button("Don't match", "/mx verifyno", "Cancel the verification", ChatFormatting.RED))
        )
    }

    suspend fun confirm(match: Boolean) {
        val c = comparison
        if (c == null) {
            ChatOut.error("No verification waiting for confirmation.")
            return
        }
        comparison = null
        _ui.value = if (match) Ui.Waiting("Waiting for the other device to confirm...") else Ui.Cancelled("emojis didn't match")
        if (match) c.match() else c.noMatch()
    }
}
