package dev.nixie.onematrix

import de.connect2x.trixnity.client.CryptoDriverModule
import de.connect2x.trixnity.client.MatrixClient
import de.connect2x.trixnity.client.MediaStoreModule
import de.connect2x.trixnity.client.RepositoriesModule
import de.connect2x.trixnity.client.create
import de.connect2x.trixnity.client.cryptodriver.vodozemac.vodozemac
import de.connect2x.trixnity.client.media.okio.okio
import de.connect2x.trixnity.client.room
import de.connect2x.trixnity.client.room.toFlowList
import de.connect2x.trixnity.client.flatten
import de.connect2x.trixnity.client.room.message.emote
import de.connect2x.trixnity.client.room.message.image
import io.ktor.http.ContentType
import de.connect2x.trixnity.client.room.message.text
import de.connect2x.trixnity.client.serverDiscovery
import de.connect2x.trixnity.client.store.Room
import de.connect2x.trixnity.client.store.TimelineEvent
import de.connect2x.trixnity.client.store.isEncrypted
import de.connect2x.trixnity.client.store.repository.exposed.exposed
import de.connect2x.trixnity.client.store.eventId
import de.connect2x.trixnity.core.model.events.m.room.EncryptedFile
import de.connect2x.trixnity.client.media.MediaService
import de.connect2x.trixnity.client.store.roomId
import de.connect2x.trixnity.client.store.sender
import de.connect2x.trixnity.client.user
import de.connect2x.trixnity.client.verification
import de.connect2x.trixnity.client.verification.SelfVerificationMethod
import de.connect2x.trixnity.client.verification.VerificationService.SelfVerificationMethods
import de.connect2x.trixnity.clientserverapi.client.MatrixClientAuthProviderData
import de.connect2x.trixnity.clientserverapi.client.classicLoginWithPassword
import de.connect2x.trixnity.clientserverapi.model.authentication.IdentifierType
import de.connect2x.trixnity.core.model.RoomId
import de.connect2x.trixnity.core.model.UserId
import de.connect2x.trixnity.core.model.events.m.RelatesTo
import de.connect2x.trixnity.core.model.events.m.room.Membership
import de.connect2x.trixnity.core.model.events.m.room.RoomMessageEventContent
import io.ktor.client.engine.java.Java
import io.ktor.http.Url
import io.r2dbc.spi.ConnectionFactoryOptions
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import net.fabricmc.loader.api.FabricLoader
import okio.Path.Companion.toOkioPath
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Owns the Trixnity [MatrixClient]: login, restoring the session on startup, sync,
 * turning incoming messages into chat lines, sending, verification and logout.
 *
 * All Matrix work runs on our own threads; anything touching Minecraft or Chatting is
 * handed to the game thread via [ChatOut.onGameThread].
 */
object MatrixSession {
    private val log = LoggerFactory.getLogger("OneMatrix")

    /** Keys and cache live here, NOT in config/, so they don't end up in shared modpacks/configs. */
    private val dataDir: Path = FabricLoader.getInstance().gameDir.resolve("onematrix-data").also { dir ->
        // folder used by the first builds (when the mod was called Matrix Chat)
        val old = dir.resolveSibling("matrixchat-data")
        if (!java.nio.file.Files.exists(dir) && java.nio.file.Files.exists(old)) runCatching { java.nio.file.Files.move(old, dir) }
    }

    // Our own threads, with the mod's class loader as context class loader. H2/R2DBC look up
    // their drivers through ServiceLoader, which needs to see the jars nested inside this mod.
    private val dispatcher = Executors.newFixedThreadPool(4) { r ->
        Thread(r, "OneMatrix").apply {
            isDaemon = true
            contextClassLoader = MatrixSession::class.java.classLoader
        }
    }.asCoroutineDispatcher()

    private val scope = CoroutineScope(
        SupervisorJob() + dispatcher + CoroutineExceptionHandler { _, e -> log.error("Matrix error", e) }
    )

    /** One shared HTTP engine (java.net.http) for login, discovery and the client. */
    private val httpEngine by lazy { Java.create() }

    /** Serializes login / logout / restore so they can't overlap. */
    private val lifecycle = Mutex()

    @Volatile
    private var client: MatrixClient? = null
    private var clientJobs: Job? = null

    val isLoggedIn: Boolean get() = client != null

    private val _status = MutableStateFlow<MatrixStatus>(
        if (OneMatrixConfig.loggedIn) MatrixStatus.Working("Reconnecting...") else MatrixStatus.LoggedOut
    )

    /** What the Matrix tab shows: login form, progress, or the rooms. */
    val status: StateFlow<MatrixStatus> = _status

    // ------------------------------------------------------------------ lifecycle

    /** Called once at game start: reconnects if we were logged in last time. */
    fun restoreIfLoggedIn() {
        if (!OneMatrixConfig.loggedIn) return
        scope.launch {
            lifecycle.withLock {
                runCatching { startClient(authProviderData = null) }
                    .onFailure {
                        log.error("Could not restore Matrix session", it)
                        _status.value = MatrixStatus.Failed("Couldn't reconnect (${it.message}). Log in again.")
                        ChatOut.error("Couldn't reconnect to Matrix (${it.message}). Log in again from the Matrix tab.")
                    }
            }
        }
    }

    /** Recovery key typed together with the password; used once right after the first sync, never stored. */
    @Volatile
    private var pendingRecoveryKey: String? = null

    /** True right after a fresh password login (not when restoring), so we only auto-verify then. */
    @Volatile
    private var freshLogin = false

    fun login(matrixId: String, password: String, homeserverOverride: String, recoveryKey: String = "") {
        if (!matrixId.startsWith("@") || ':' !in matrixId) {
            _status.value = MatrixStatus.Failed("Matrix ID must look like @name:server.org")
            return
        }
        if (password.isEmpty()) {
            _status.value = MatrixStatus.Failed("Enter your password first.")
            return
        }
        _status.value = MatrixStatus.Working("Logging in as $matrixId...")
        scope.launch {
            lifecycle.withLock {
                runCatching {
                    stopClient(deleteData = true) // fresh login = fresh store
                    pendingRecoveryKey = recoveryKey.trim().ifEmpty { null }
                    freshLogin = true

                    val userId = UserId(matrixId)
                    val baseUrl = if (homeserverOverride.isNotBlank()) {
                        Url(homeserverOverride.trimEnd('/'))
                    } else {
                        userId.serverDiscovery(httpClientEngine = httpEngine).getOrElse {
                            throw IllegalStateException(
                                "couldn't find the homeserver for ${userId.domain}. " +
                                    "Fill in 'Homeserver URL' in the settings.", it
                            )
                        }
                    }
                    val auth = MatrixClientAuthProviderData.classicLoginWithPassword(
                        baseUrl = baseUrl,
                        identifier = IdentifierType.User(userId.full),
                        password = password,
                        initialDeviceDisplayName = "Minecraft (OneMatrix)",
                        httpClientEngine = httpEngine,
                    ).getOrElse {
                        throw IllegalStateException(
                            "login failed (${it::class.simpleName}): ${it.message}. If your server only supports \"Sign in with browser\" " +
                                "(OIDC / MAS), password login isn't available yet.", it
                        )
                    }
                    startClient(auth)
                    OneMatrixConfig.loggedIn = true
                    OneMatrixConfig.matrixId = userId.full
                    ChatOut.onGameThread { OneMatrixConfig.save() }
                }.onFailure {
                    log.error("Matrix login failed", it)
                    _status.value = MatrixStatus.Failed("Login failed: ${it.message}")
                }
            }
        }
    }

    fun logout() {
        scope.launch {
            lifecycle.withLock {
                val c = client
                if (c != null) runCatching { c.logout() }.onFailure { log.warn("Server logout failed", it) }
                stopClient(deleteData = true)
                _status.value = MatrixStatus.LoggedOut
                OneMatrixConfig.loggedIn = false
                OneMatrixConfig.savedTabs = ""
                ChatOut.onGameThread { OneMatrixConfig.save() }
                ChatOut.toast("OneMatrix", "Logged out and removed local Matrix data.")
            }
        }
    }

    /** Called when the game closes. */
    fun shutdown() {
        runBlocking {
            withTimeoutOrNull(3.seconds) {
                client?.let {
                    runCatching { it.stopSync() }
                    runCatching { it.closeSuspending() }
                }
            }
        }
    }

    private suspend fun startClient(authProviderData: MatrixClientAuthProviderData?) {
        Files.createDirectories(dataDir.resolve("media"))
        val c = MatrixClient.create(
            repositoriesModule = RepositoriesModule.exposed(database()),
            mediaStoreModule = MediaStoreModule.okio(dataDir.resolve("media").toOkioPath()),
            cryptoDriverModule = CryptoDriverModule.vodozemac(),
            authProviderData = authProviderData,
            coroutineContext = dispatcher,
        ) {
            name = "OneMatrix"
            httpClientEngine = httpEngine
        }.getOrThrow()

        client = c
        _status.value = MatrixStatus.LoggedIn(c.userId.full)
        c.startSync()
        clientJobs = scope.launch {
            launch { listenForMessages(c) }
            launch { keepRoomListUpdated(c) }
            launch { announceWhenReady(c) }
            launch { DeviceVerification.watchIncoming(c) }
        }
    }

    private suspend fun stopClient(deleteData: Boolean) {
        clientJobs?.cancel()
        clientJobs = null
        client?.let {
            runCatching { it.stopSync() }
            runCatching { it.closeSuspending() }
        }
        client = null
        clearLive()
        ChatOut.onGameThread {
            MatrixTabs.closeAll()
            MatrixTabs.updateRooms(emptyList())
        }
        if (deleteData) dataDir.toFile().deleteRecursively()
    }

    private fun database(): R2dbcDatabase {
        Files.createDirectories(dataDir)
        val dbPath = dataDir.resolve("matrix").toAbsolutePath().toString()
        return R2dbcDatabase.connect(databaseConfig = {
            connectionFactoryOptions {
                option(ConnectionFactoryOptions.DRIVER, "h2")
                option(ConnectionFactoryOptions.PROTOCOL, "file")
                option(ConnectionFactoryOptions.DATABASE, dbPath)
            }
        })
    }

    // ------------------------------------------------------------------ incoming

    private suspend fun announceWhenReady(c: MatrixClient) {
        c.initialSyncDone.first { it }
        ChatOut.toast("OneMatrix", "Connected as ${c.userId.full}")
        ChatOut.onGameThread {
            MatrixTabs.syncAllTab()
            MatrixTabs.restoreSavedTabs()
            if (MatrixTabs.chattingTabsBlocked()) {
                ChatOut.add(
                    net.minecraft.network.chat.Component.literal(ChatOut.SYSTEM_PREFIX)
                        .append("Chatting only shows tabs on Hypixel right now. ")
                        .append(ChatOut.button("fix", "/mx fixtabs", "Turn off \"Enable Tabs Only on Hypixel\" in Chatting"))
                )
            }
        }
        // Tell the user if this login still needs verifying for encrypted rooms.
        val state = withTimeoutOrNull(30.seconds) {
            c.verification.getSelfVerificationMethods()
                .first { it !is SelfVerificationMethods.PreconditionsNotMet }
        }
        val wasFresh = freshLogin
        val key = pendingRecoveryKey
        freshLogin = false
        pendingRecoveryKey = null
        when {
            state is SelfVerificationMethods.NoCrossSigningEnabled && wasFresh ->
                ChatOut.info(
                    "Your account has no encryption verification set up, so there is nothing to verify. " +
                        "Unencrypted rooms work already; for encrypted rooms set up a recovery key in Element first."
                )
            state !is SelfVerificationMethods.CrossSigningEnabled -> {}
            !wasFresh -> ChatOut.info(
                "This login isn't verified yet, so encrypted rooms may show [unable to decrypt]. " +
                    "Open the Matrix tab in the Social window to verify it."
            )
            key != null -> verifyWithSecret(state, key)
            else -> startDeviceVerification(c, state)
        }
    }

    /** Sends a verification request to your other devices and walks you through the emoji check. */
    private suspend fun startDeviceVerification(c: MatrixClient, state: SelfVerificationMethods.CrossSigningEnabled) {
        val method = state.methods.filterIsInstance<SelfVerificationMethod.CrossSignedDeviceVerification>().firstOrNull()
        if (method == null) {
            ChatOut.info(
                "No other device to verify with. Paste your recovery key in the Matrix tab and press Verify."
            )
            return
        }
        method.createDeviceVerification()
            .onSuccess { DeviceVerification.run(it, weRequested = true) }
            .onFailure { ChatOut.toast("OneMatrix", "Couldn't start verification: ${it.message}", isError = true) }
    }

    /** `/mx verify` and the "Verify with another device" button. */
    fun verifyWithOtherDevice() {
        val c = client ?: return ChatOut.toast("OneMatrix", "Log in first.", isError = true)
        scope.launch {
            when (val state = awaitSelfVerificationState(c)) {
                null -> ChatOut.toast("OneMatrix", "Still syncing, try again in a moment.", isError = true)
                is SelfVerificationMethods.AlreadyCrossSigned -> ChatOut.toast("OneMatrix", "This login is already verified.")
                is SelfVerificationMethods.CrossSigningEnabled -> startDeviceVerification(c, state)
                else -> ChatOut.toast("OneMatrix", "Nothing to verify against (no recovery key set up in Element).", isError = true)
            }
        }
    }

    fun confirmVerification(match: Boolean) {
        scope.launch { DeviceVerification.confirm(match) }
    }

    private suspend fun awaitSelfVerificationState(c: MatrixClient): SelfVerificationMethods? =
        withTimeoutOrNull(30.seconds) {
            c.verification.getSelfVerificationMethods().first { it !is SelfVerificationMethods.PreconditionsNotMet }
        }

    private suspend fun verifyWithSecret(state: SelfVerificationMethods.CrossSigningEnabled, secret: String) {
        // Recovery keys look like "EsTx xxxx xxxx ..."; anything else is treated as a passphrase.
        val looksLikeKey = secret.replace(" ", "").let { it.length == 48 && it.startsWith("Es") }
        val result = if (looksLikeKey) {
            state.methods.filterIsInstance<SelfVerificationMethod.AesHmacSha2RecoveryKey>().firstOrNull()?.verify(secret)
        } else {
            state.methods.filterIsInstance<SelfVerificationMethod.AesHmacSha2RecoveryKeyWithPbkdf2Passphrase>()
                .firstOrNull()?.verify(secret)
        }
        when {
            result == null -> ChatOut.toast(
                "OneMatrix",
                if (looksLikeKey) "Recovery key verification isn't available for this account."
                else "That isn't a recovery key, and this account has no passphrase.",
                isError = true,
            )
            result.isSuccess -> ChatOut.toast(
                "OneMatrix",
                "Verified! Encrypted rooms will now decrypt (older messages load from key backup).",
            )
            else -> ChatOut.toast("OneMatrix", "Wrong key: ${result.exceptionOrNull()?.message}", isError = true)
        }
    }

    /** Keeps [MatrixTabs] in sync with our joined rooms and their names. */
    private suspend fun keepRoomListUpdated(c: MatrixClient) {
        c.room.getAll()
            .flatMapLatest { rooms ->
                if (rooms.isEmpty()) flowOf(emptyList())
                else combine(rooms.values) { it.filterNotNull().toList() }
            }
            .debounce(500.milliseconds)
            .collectLatest { rooms ->
                val refs = rooms
                    .filter { it.membership == Membership.JOIN }
                    .map { MatrixTabs.RoomRef(it.roomId.full, roomName(c, it), it.isDirect, it.avatarUrl) }
                ChatOut.onGameThread { MatrixTabs.updateRooms(refs) }
            }
    }

    /** Event ids already printed, so a re-delivered sync response can't print them again. */
    private val shown = object : LinkedHashSet<String>() {}

    private suspend fun listenForMessages(c: MatrixClient) {
        val startedAt = System.currentTimeMillis()
        c.room.getTimelineEventsFromNowOn(decryptionTimeout = 10.seconds).collect { event ->
            if (!OneMatrixConfig.enabled) return@collect
            // The first sync after logging in contains old history. That belongs in the window, not in chat.
            if (event.event.originTimestamp < startedAt - 60_000) return@collect
            val id = event.eventId.full
            synchronized(shown) {
                if (!shown.add(id)) return@collect
                if (shown.size > 2000) shown.remove(shown.first())
            }
            runCatching { handleEvent(c, event) }.onFailure { log.warn("Couldn't show Matrix event", it) }
        }
    }

    /** Text of a timeline event, or null for events that aren't messages (state, reactions, ...). */
    private fun describe(event: TimelineEvent): Pair<String, Boolean>? {
        val content = event.content
        val message: RoomMessageEventContent? = content?.getOrNull() as? RoomMessageEventContent
        return when {
            message is RoomMessageEventContent.FileBased -> {
                val kind = when (message) {
                    is RoomMessageEventContent.FileBased.Image -> "image"
                    is RoomMessageEventContent.FileBased.Video -> "video"
                    is RoomMessageEventContent.FileBased.Audio -> "audio"
                    else -> "file"
                }
                // Newer clients put the caption in body and the file name in filename.
                val name = message.fileName ?: message.body
                val caption = if (message.fileName != null && message.body != message.fileName) " - ${message.body}" else ""
                "[$kind] $name$caption".replace('\n', ' ') to false
            }
            message != null -> {
                val edited = message.relatesTo is RelatesTo.Replace
                val text = (if (edited) "(edited) " else "") + message.body.replace('\n', ' ')
                text to (message is RoomMessageEventContent.TextBased.Emote)
            }
            // encrypted but we have no key for it
            event.isEncrypted && (content == null || content.isFailure) -> "[unable to decrypt]" to false
            else -> null
        }
    }

    private fun attachmentOf(event: TimelineEvent): Attachment? {
        val m = event.content?.getOrNull() as? RoomMessageEventContent.FileBased ?: return null
        val kind = when (m) {
            is RoomMessageEventContent.FileBased.Image -> "image"
            is RoomMessageEventContent.FileBased.Video -> "video"
            is RoomMessageEventContent.FileBased.Audio -> "audio"
            else -> "file"
        }
        return Attachment(kind, m.fileName ?: m.body, m.url, m.file)
    }

    private val avatars = java.util.concurrent.ConcurrentHashMap<String, String>()

    private suspend fun senderAvatar(c: MatrixClient, roomId: RoomId, sender: UserId): String? {
        val key = roomId.full + sender.full
        avatars[key]?.let { return it.ifEmpty { null } }
        val url = withTimeoutOrNull(2.seconds) { c.user.getById(roomId, sender).firstOrNull()?.event?.content?.avatarUrl }
        avatars[key] = url ?: ""
        return url
    }

    private val imageBytes = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    /** Downloads (and decrypts) an attachment or avatar. [size] asks the server for a square thumbnail. */
    suspend fun loadImage(url: String?, file: EncryptedFile?, size: Int?): ByteArray? {
        val c = client ?: return null
        val mediaService = c.di.get<MediaService>()
        val key = (file?.url ?: url ?: return null) + "@" + (size ?: 0)
        imageBytes[key]?.let { return it }
        val media = runCatching {
            when {
                file != null -> mediaService.getEncryptedMedia(file, 25_000_000L).getOrNull()
                size != null -> mediaService.getThumbnail(url!!, size.toLong(), size.toLong(), 25_000_000L).getOrNull()
                else -> mediaService.getMedia(url!!, 25_000_000L).getOrNull()
            }
        }.getOrNull() ?: return null
        val out = java.io.ByteArrayOutputStream()
        media.collect { chunk -> out.write(chunk) }
        val bytes = out.toByteArray()
        if (imageBytes.size > 150) imageBytes.clear()
        imageBytes[key] = bytes
        return bytes
    }

    private const val SOURCE_URL = "https://github.com/JustNeoNixy/OneMatrix"

    private val senderNames = java.util.concurrent.ConcurrentHashMap<String, String>()

    private suspend fun senderName(c: MatrixClient, roomId: RoomId, sender: UserId): String =
        senderNames.getOrPut(roomId.full + sender.full) {
            withTimeoutOrNull(2.seconds) { c.user.getById(roomId, sender).firstOrNull()?.name } ?: sender.localpart
        }

    private class LiveTimeline(val job: kotlinx.coroutines.Job, val state: kotlinx.coroutines.flow.MutableStateFlow<List<ChatLine>>)

    /** Timelines of rooms opened this session. Kept (up to [MAX_LIVE]) so reopening a room is instant. */
    private val live = object : LinkedHashMap<String, LiveTimeline>(16, 0.75f, true) {}
    private const val MAX_LIVE = 8

    private fun clearLive() = synchronized(live) {
        live.values.forEach { it.job.cancel() }
        live.clear()
    }

    /**
     * The last messages of a room, newest at the end. Nothing is loaded until a room is opened for the
     * first time; after that the timeline keeps updating in the background and reopening shows it at once.
     */
    fun timeline(roomId: String): kotlinx.coroutines.flow.StateFlow<List<ChatLine>> = synchronized(live) {
        live[roomId]?.let { return it.state }
        val c = client ?: return kotlinx.coroutines.flow.MutableStateFlow(emptyList())
        val state = kotlinx.coroutines.flow.MutableStateFlow<List<ChatLine>>(emptyList())
        val job = scope.launch { buildTimeline(c, RoomId(roomId)).collect { state.value = it } }
        live[roomId] = LiveTimeline(job, state)
        while (live.size > MAX_LIVE) {
            val eldest = live.entries.first()
            eldest.value.job.cancel()
            live.remove(eldest.key)
        }
        state
    }

    private fun buildTimeline(c: MatrixClient, id: RoomId): kotlinx.coroutines.flow.Flow<List<ChatLine>> =
        c.room.getLastTimelineEvents(id) {
            decryptionTimeout = 5.seconds
            fetchTimeout = 10.seconds
        }
            .toFlowList(kotlinx.coroutines.flow.MutableStateFlow(80))
            .flatten()
            .map { events ->
                events.reversed().mapNotNull { e ->
                    val (body, emote) = describe(e) ?: return@mapNotNull null
                    ChatLine(
                        id = e.eventId.full,
                        sender = senderName(c, id, e.sender),
                        body = body,
                        time = e.event.originTimestamp,
                        avatar = senderAvatar(c, id, e.sender),
                        attachment = attachmentOf(e),
                        own = e.sender == c.userId,
                        emote = emote,
                    )
                }
            }

    private suspend fun handleEvent(c: MatrixClient, event: TimelineEvent) {
        val roomId = event.roomId
        val (body, emote) = describe(event) ?: return

        val own = event.sender == c.userId
        val senderName = senderName(c, roomId, event.sender)

        // A brand-new room/DM may not be in the (debounced) room list yet, so look it up now.
        val room = withTimeoutOrNull(2.seconds) { c.room.getById(roomId).firstOrNull() }
        val ref = MatrixTabs.RoomRef(
            roomId = roomId.full,
            name = room?.let { roomName(c, it) } ?: roomId.full,
            isDirect = room?.isDirect ?: false,
            avatarUrl = room?.avatarUrl,
        )

        ChatOut.onGameThread {
            val key = MatrixTabs.ensureRoom(ref)
            MatrixTabs.setPreview(key, (if (own) "You: " else "") + body, System.currentTimeMillis())
            MatrixTabs.onMessage(key, own)
            ChatOut.add(ChatOut.message(key, senderName, body, emote, own))
            if (!own) MatrixNotifier.onMessage(key, ref, senderName, body)
        }
    }

    private suspend fun roomName(c: MatrixClient, room: Room): String {
        val n = room.name
        n?.explicitName?.takeIf { it.isNotBlank() }?.let { return it }
        val heroes = n?.heroes.orEmpty()
        if (heroes.isNotEmpty()) {
            val names = heroes.take(3).map { hero ->
                withTimeoutOrNull(1.seconds) { c.user.getById(room.roomId, hero).firstOrNull()?.name }
                    ?: hero.localpart
            }
            return names.joinToString(", ") + if (n!!.otherUsersCount > 0) " +${n.otherUsersCount}" else ""
        }
        return room.roomId.full
    }

    // ------------------------------------------------------------------ outgoing

    fun send(key: String, text: String, emote: Boolean = false) {
        val c = client ?: return ChatOut.error("Not logged in. Open the Matrix tab in the Social window to log in.")
        val room = MatrixTabs.room(key) ?: return ChatOut.error("Unknown room '$key'. Try /mx rooms")
        if (text.isBlank()) return
        scope.launch {
            runCatching {
                c.room.sendMessage(RoomId(room.roomId)) {
                    // external_url is invisible in the message and lets us mark where it came from
                    content(
                        if (emote) RoomMessageEventContent.TextBased.Emote(body = text, externalUrl = SOURCE_URL)
                        else RoomMessageEventContent.TextBased.Text(body = text, externalUrl = SOURCE_URL)
                    )
                }
            }.onFailure {
                log.error("Send failed", it)
                ChatOut.error("Couldn't send to ${room.name}: ${it.message}")
            }
        }
        // No local echo: the message shows up when the server sends it back (also from other devices).
    }

    /** Sends image bytes (PNG/JPEG) to a room, encrypted if the room is. [caption] becomes the message text. */
    fun sendImage(key: String, bytes: ByteArray, fileName: String, caption: String = "") {
        val c = client ?: return ChatOut.toast("OneMatrix", "Not logged in.", isError = true)
        val room = MatrixTabs.room(key) ?: return
        scope.launch {
            runCatching {
                val dims = runCatching { javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(bytes)) }.getOrNull()
                val type = if (fileName.endsWith(".jpg", true) || fileName.endsWith(".jpeg", true)) ContentType.Image.JPEG else ContentType.Image.PNG
                c.room.sendMessage(RoomId(room.roomId)) {
                    image(
                        body = caption.ifBlank { fileName },
                        image = flowOf(bytes),
                        fileName = fileName,
                        type = type,
                        size = bytes.size.toLong(),
                        height = dims?.height,
                        width = dims?.width,
                    )
                }
            }.onFailure {
                log.error("Image send failed", it)
                ChatOut.toast("OneMatrix", "Couldn't send the image: ${it.message}", isError = true)
            }
        }
    }

    private val clipboardThread = Executors.newSingleThreadExecutor { r ->
        Thread(r, "OneMatrix clipboard").apply { isDaemon = true }
    }

    /**
     * The image on the system clipboard as PNG bytes, or null if there isn't one. AWT's clipboard can
     * hang on some systems, so this gives up after half a second.
     */
    fun clipboardPng(): ByteArray? = runCatching {
        clipboardThread.submit(java.util.concurrent.Callable {
            val cb = java.awt.Toolkit.getDefaultToolkit().systemClipboard
            if (!cb.isDataFlavorAvailable(java.awt.datatransfer.DataFlavor.imageFlavor)) return@Callable null
            val img = cb.getData(java.awt.datatransfer.DataFlavor.imageFlavor) as java.awt.Image
            val bi = java.awt.image.BufferedImage(img.getWidth(null), img.getHeight(null), java.awt.image.BufferedImage.TYPE_INT_ARGB)
            bi.createGraphics().apply { drawImage(img, 0, 0, null); dispose() }
            java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(bi, "png", it) }.toByteArray()
        }).get(500, java.util.concurrent.TimeUnit.MILLISECONDS)
    }.getOrNull()

    // ------------------------------------------------------------------ verification

    fun verify(recoveryKeyOrPassphrase: String) {
        val c = client ?: return ChatOut.toast("OneMatrix", "Log in first.", isError = true)
        val secret = recoveryKeyOrPassphrase.trim()
        if (secret.isEmpty()) return ChatOut.toast("OneMatrix", "Paste your recovery key first.", isError = true)
        ChatOut.info("Verifying this login...")
        scope.launch {
            when (val state = awaitSelfVerificationState(c)) {
                null -> ChatOut.toast("OneMatrix", "Still syncing, try again in a moment.", isError = true)
                is SelfVerificationMethods.AlreadyCrossSigned ->
                    ChatOut.toast("OneMatrix", "This login is already verified.")
                is SelfVerificationMethods.NoCrossSigningEnabled ->
                    ChatOut.toast(
                        "OneMatrix",
                        "Your account has no recovery key set up yet. Set one up in Element first.",
                        isError = true,
                    )
                is SelfVerificationMethods.CrossSigningEnabled -> verifyWithSecret(state, secret)
                else -> ChatOut.toast("OneMatrix", "Can't verify right now.", isError = true)
            }
        }
    }

    // ------------------------------------------------------------------ status

    fun printStatus() {
        val c = client
        if (c == null) {
            ChatOut.info(if (OneMatrixConfig.loggedIn) "Connecting..." else "Not logged in.")
            return
        }
        scope.launch {
            val verified = withTimeoutOrNull(2.seconds) {
                c.verification.getSelfVerificationMethods().first() is SelfVerificationMethods.AlreadyCrossSigned
            }
            ChatOut.info(
                "Logged in as ${c.userId.full} (device ${c.deviceId}), sync: ${c.syncState.value}, " +
                    "verified: ${when (verified) { true -> "yes"; false -> "no"; null -> "unknown" }}"
            )
        }
    }
}

sealed interface MatrixStatus {
    data object LoggedOut : MatrixStatus
    data class Working(val text: String) : MatrixStatus
    data class LoggedIn(val userId: String) : MatrixStatus
    data class Failed(val message: String) : MatrixStatus
}
