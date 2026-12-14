@file:OptIn(ExperimentalOneConfigUiApi::class)

package io.github.justneonixy.matrixchat

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.polyfrost.compose.backend.PolyBitmap
import org.polyfrost.compose.backend.asComposeImageBitmap
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val decoded = java.util.concurrent.ConcurrentHashMap<String, ImageBitmap>()

/** Loads an image through the Matrix media API (decrypting it if needed) and decodes it for Compose. */
@Composable
private fun rememberMatrixImage(url: String?, file: de.connect2x.trixnity.core.model.events.m.room.EncryptedFile?, size: Int?): ImageBitmap? {
    val key = (file?.url ?: url ?: "") + "@" + (size ?: 0)
    val state = produceState(decoded[key], key) {
        if (value != null || key.startsWith("@")) return@produceState
        value = withContext(Dispatchers.IO) {
            val bytes = MatrixSession.loadImage(url, file, size) ?: return@withContext null
            runCatching { PolyBitmap.decode(bytes)!!.asComposeImageBitmap() }.getOrNull()
        }?.also {
            if (decoded.size > 200) decoded.clear()
            decoded[key] = it
        }
    }
    return state.value
}

/** Round avatar. Falls back to the first letter of the name while loading or when there is none. */
@Composable
fun Avatar(url: String?, name: String, size: Dp) {
    val theme = OneConfigTheme.current
    val bitmap = rememberMatrixImage(url, null, (size.value * 2).toInt().coerceAtLeast(32))
    Box(Modifier.size(size).clip(CircleShape).background(theme.textColorSecondary.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = name, modifier = Modifier.size(size), contentScale = ContentScale.Crop)
        } else {
            Text(
                name.trimStart('@', '#', ' ').take(1).uppercase().ifEmpty { "?" },
                color = theme.textColor,
                style = OneConfigTheme.typography.label,
            )
        }
    }
}

/** An image is shown inline (click to expand); other files show their name. */
@Composable
fun AttachmentView(att: Attachment, caption: String) {
    val theme = OneConfigTheme.current
    if (att.kind != "image") {
        Text("[${att.kind}] ${att.name}", color = theme.textColor, style = OneConfigTheme.typography.body)
        return
    }
    var expanded by remember(att) { mutableStateOf(false) }
    val bitmap = rememberMatrixImage(att.url, att.file, if (expanded) null else 640)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (bitmap != null) {
            Image(
                bitmap,
                contentDescription = att.name,
                modifier = Modifier
                    .widthIn(max = if (expanded) 640.dp else 320.dp)
                    .heightIn(max = if (expanded) 480.dp else 240.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickableNoRipple { expanded = !expanded },
                contentScale = ContentScale.Fit,
            )
        } else {
            Text("Loading ${att.name}...", color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
        }
        val text = caption.removePrefix("[image] ${att.name}").removePrefix(" - ")
        if (text.isNotBlank()) Text(text, color = theme.textColor, style = OneConfigTheme.typography.body)
    }
}

@Composable
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
