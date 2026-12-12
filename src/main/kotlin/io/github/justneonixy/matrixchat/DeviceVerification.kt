package io.github.justneonixy.matrixchat

import de.connect2x.trixnity.client.MatrixClient
import de.connect2x.trixnity.client.verification
import de.connect2x.trixnity.client.verification.ActiveDeviceVerification
import de.connect2x.trixnity.client.verification.ActiveSasVerificationMethod
import de.connect2x.trixnity.client.verification.ActiveSasVerificationState
import de.connect2x.trixnity.client.verification.ActiveVerificationState
import de.connect2x.trixnity.core.model.events.m.key.verification.VerificationMethod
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
    @Volatile
    private var comparison: ActiveSasVerificationState.ComparisonByUser? = null

    /** Follows one verification until it is done or cancelled. [weRequested]: we sent the request. */
    suspend fun run(verification: ActiveDeviceVerification, weRequested: Boolean) {
        verification.state.collectLatest { state ->
            when (state) {
                is ActiveVerificationState.OwnRequest ->
                    ChatOut.info("Request sent. Open Element (or another app you're logged in with) and accept it.")

                is ActiveVerificationState.TheirRequest -> {
                    ChatOut.info("Another device of yours wants to verify this Minecraft login. Accepting...")
                    state.ready()
                }

                is ActiveVerificationState.Ready ->
                    if (weRequested && VerificationMethod.Sas in state.methods) state.start(VerificationMethod.Sas)

                is ActiveVerificationState.Start ->
                    (state.method as? ActiveSasVerificationMethod)?.let { watchSas(it) }

                is ActiveVerificationState.Done -> {
                    comparison = null
                    ChatOut.toast("Matrix Chat", "Verified! Encrypted rooms will now decrypt.")
                }

                is ActiveVerificationState.Cancel -> {
                    comparison = null
                    ChatOut.toast("Matrix Chat", "Verification cancelled: ${state.content.message}", isError = true)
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
        if (match) c.match() else c.noMatch()
    }
}
