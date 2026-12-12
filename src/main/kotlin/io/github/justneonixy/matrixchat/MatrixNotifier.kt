package io.github.justneonixy.matrixchat

import org.polyfrost.oneconfig.api.notifications.v1.NotificationAction
import org.polyfrost.oneconfig.api.notifications.v1.NotificationType
import org.polyfrost.oneconfig.api.notifications.v1.Notifications

/** Pop-up toasts (OneConfig notifications) for new Matrix messages. Game thread only. */
object MatrixNotifier {
    private const val OFF = 0
    private const val DMS_ONLY = 1

    fun onMessage(key: String, room: MatrixTabs.RoomRef, sender: String, body: String) {
        val mode = MatrixChatConfig.notifyMode
        if (mode == OFF || (mode == DMS_ONLY && !room.isDirect)) return
        if (!MatrixChatConfig.notifyWhileViewing && MatrixTabs.isViewing(key)) return
        if (MatrixScreen.openRoomKey == key) return

        val title = if (room.isDirect) sender else "$sender in ${room.name}"
        val preview = if (body.length > 140) body.take(139) + "…" else body
        Notifications.send(
            title = title,
            message = preview,
            type = NotificationType.INFO,
            durationMillis = MatrixChatConfig.notifySeconds.toLong() * 1000L,
            actions = listOf(
                NotificationAction("Reply", true, Runnable { MatrixScreen.open(key) }),
                NotificationAction("Open tab", false, Runnable { MatrixTabs.open(key, true) }),
            ),
            onClick = Runnable { MatrixScreen.open(key) },
        )
    }
}
