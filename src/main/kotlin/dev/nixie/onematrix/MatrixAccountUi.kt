@file:OptIn(ExperimentalOneConfigUiApi::class)

package dev.nixie.onematrix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.SurfaceKind
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.TextField
import org.polyfrost.oneconfig.api.ui.v1.components.themedSurface
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

/**
 * The right-hand side of the Matrix tab (and of the standalone window): login form while logged out,
 * the verification card while a verification is running, and otherwise the chat.
 *
 * Login and verification live here instead of in the settings menu so the password is only ever
 * held in memory (the field is masked) and never lands in a config file. It also works on the
 * main menu, where there is no game chat to print into.
 */
@Composable
internal fun MatrixContent(key: String?, modifier: Modifier = Modifier) {
    val theme = OneConfigTheme.current
    val status by MatrixSession.status.collectAsState()
    val verify by DeviceVerification.ui.collectAsState()
    val room = key?.let { MatrixTabs.room(it) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(theme.spacing.m)) {
        if (verify !is DeviceVerification.Ui.Idle && status is MatrixStatus.LoggedIn) VerifyCard(verify)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                status !is MatrixStatus.LoggedIn -> LoginCard(status, Modifier.fillMaxSize())
                key == null || room == null -> AccountCard((status as MatrixStatus.LoggedIn).userId, Modifier.fillMaxSize())
                else -> RoomView(key, room, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun LoginCard(status: MatrixStatus, modifier: Modifier) {
    val theme = OneConfigTheme.current
    var id by remember { mutableStateOf(OneMatrixConfig.matrixId) }
    var password by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    val working = status as? MatrixStatus.Working

    fun submit() {
        val pw = password
        password = ""
        MatrixSession.login(id.trim(), pw, server.trim())
    }

    Column(
        modifier.themedSurface(SurfaceKind.Card).padding(theme.spacing.l),
        verticalArrangement = Arrangement.spacedBy(theme.spacing.m),
    ) {
        Text("Log in to Matrix", color = theme.textColor, style = OneConfigTheme.typography.label)
        Text(
            "Your password is only kept in memory until you press Log in. It's never written to a file and never sent to " +
                "the Minecraft server. Minecraft will appear as a device called \"Minecraft (OneMatrix)\" in your Matrix app.",
            color = theme.textColorSecondary,
            style = OneConfigTheme.typography.small,
        )
        if (working != null) {
            Text(working.text, color = theme.textColor, style = OneConfigTheme.typography.body)
            return@Column
        }
        (status as? MatrixStatus.Failed)?.let {
            Text(it.message, color = theme.textColor, style = OneConfigTheme.typography.body)
        }
        TextField(
            value = id,
            onValueChange = { id = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = "@you:matrix.org",
            label = "Matrix ID",
        )
        TextField(
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = "Password",
            label = "Password",
            masked = true,
            onSubmit = ::submit,
        )
        TextField(
            value = server,
            onValueChange = { server = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = "Only if detecting it from your ID fails, e.g. https://matrix.example.org",
            label = "Homeserver (optional)",
        )
        TextButton("Log in", onClick = ::submit, style = ControlStyle.Primary)
    }
}

/** Shown when nothing is selected: who you are, plus the encryption setup. */
@Composable
private fun AccountCard(userId: String, modifier: Modifier) {
    val theme = OneConfigTheme.current
    var recoveryKey by remember { mutableStateOf("") }
    Column(
        modifier.themedSurface(SurfaceKind.Card).padding(theme.spacing.l),
        verticalArrangement = Arrangement.spacedBy(theme.spacing.m),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            EmptyState("Pick a room or DM on the left.", Modifier.fillMaxSize())
        }
        Text("Logged in as $userId", color = theme.textColor, style = OneConfigTheme.typography.label)
        Text(
            "Encrypted rooms need this device to be verified. If messages show as unable to decrypt, verify it " +
                "from another device (emoji check) or with your recovery key.",
            color = theme.textColorSecondary,
            style = OneConfigTheme.typography.small,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(theme.spacing.m), verticalAlignment = Alignment.CenterVertically) {
            TextButton("Verify with another device", onClick = { MatrixSession.verifyWithOtherDevice() })
            TextButton("Log out", onClick = { MatrixSession.logout() })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(theme.spacing.m), verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = recoveryKey,
                onValueChange = { recoveryKey = it },
                modifier = Modifier.weight(1f),
                placeholder = "Recovery key or passphrase",
                label = "Recovery key",
                masked = true,
            )
            TextButton("Verify", onClick = {
                val k = recoveryKey
                recoveryKey = ""
                MatrixSession.verify(k)
            })
        }
    }
}

@Composable
private fun VerifyCard(state: DeviceVerification.Ui) {
    val theme = OneConfigTheme.current
    Column(
        Modifier.fillMaxWidth().themedSurface(SurfaceKind.Card).padding(theme.spacing.l),
        verticalArrangement = Arrangement.spacedBy(theme.spacing.m),
    ) {
        Text("Verify this device", color = theme.textColor, style = OneConfigTheme.typography.label)
        when (state) {
            is DeviceVerification.Ui.Waiting ->
                Text(state.text, color = theme.textColorSecondary, style = OneConfigTheme.typography.body)

            is DeviceVerification.Ui.Compare -> {
                Text(
                    "Your other device should show the same emojis, in the same order. Only confirm if they match.",
                    color = theme.textColorSecondary,
                    style = OneConfigTheme.typography.body,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(theme.spacing.l)) {
                    state.emojis.forEach { (emoji, name) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(emoji, color = theme.textColor, style = OneConfigTheme.typography.label.copy(fontSize = 26.sp))
                            Text(name, color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1)
                        }
                    }
                }
                Text(
                    "Numbers (if an emoji doesn't draw): " + state.numbers.joinToString(" - "),
                    color = theme.textColorSecondary,
                    style = OneConfigTheme.typography.small,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(theme.spacing.m)) {
                    TextButton("They match", onClick = { MatrixSession.confirmVerification(true) }, style = ControlStyle.Primary)
                    TextButton("They don't match", onClick = { MatrixSession.confirmVerification(false) })
                }
            }

            is DeviceVerification.Ui.Done -> {
                Text("Verified. Encrypted rooms will now decrypt.", color = theme.textColor, style = OneConfigTheme.typography.body)
                TextButton("OK", onClick = { DeviceVerification.dismiss() })
            }

            is DeviceVerification.Ui.Cancelled -> {
                Text("Verification cancelled: ${state.reason}", color = theme.textColor, style = OneConfigTheme.typography.body)
                TextButton("OK", onClick = { DeviceVerification.dismiss() })
            }

            DeviceVerification.Ui.Idle -> {}
        }
    }
}
