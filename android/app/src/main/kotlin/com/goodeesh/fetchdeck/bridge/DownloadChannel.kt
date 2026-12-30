package com.goodeesh.fetchdeck.bridge

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.goodeesh.fetchdeck.data.AppDatabase
import com.goodeesh.fetchdeck.engine.CoordinatorSettings
import com.goodeesh.fetchdeck.engine.DownloadCoordinator
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

class DownloadChannel(
    private val activity: Activity,
    flutterEngine: FlutterEngine,
) : MethodChannel.MethodCallHandler, EventChannel.StreamHandler {
    companion object {
        const val METHOD_CHANNEL = "com.goodeesh.fetchdeck/core"
        const val EVENT_CHANNEL = "com.goodeesh.fetchdeck/events"
        const val REQ_NOTIF = 7001
        const val REQ_PICK_FOLDER = 7002
        const val REQ_PICK_TORRENT = 7003
    }

    private val coordinator = DownloadCoordinator.get(activity.applicationContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val methodChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, METHOD_CHANNEL)
    private val eventChannel = EventChannel(flutterEngine.dartExecutor.binaryMessenger, EVENT_CHANNEL)

    private var eventSink: EventChannel.EventSink? = null
    private var snapshotJob: Job? = null

    private var pendingIntentUri: String? = null
    private var pendingFolderResult: MethodChannel.Result? = null
    private var pendingTorrentResult: MethodChannel.Result? = null
    private var pendingNotifResult: MethodChannel.Result? = null

    init {
        methodChannel.setMethodCallHandler(this)
        eventChannel.setStreamHandler(this)
    }

    fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val extracted: String? = when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() }
                if (text != null) {
                    extractFirstUrlOrRaw(text)
                } else {
                    @Suppress("DEPRECATION")
                    val streamUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    streamUri?.let { uri ->
                        if (uri.scheme == "content" && isTorrentIntent(intent, uri)) {
                            runCatching { copyContentTorrentToCache(uri) }.getOrNull() ?: uri.toString()
                        } else {
                            uri.toString()
                        }
                    }
                }
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                if (uri.scheme == "content" && isTorrentIntent(intent, uri)) {
                    runCatching { copyContentTorrentToCache(uri) }.getOrNull() ?: uri.toString()
                } else {
                    uri.toString()
                }
            }
            else -> null
        }
        if (!extracted.isNullOrBlank()) {
            pendingIntentUri = extracted
            eventSink?.success(mapOf("type" to "incomingUri", "uri" to extracted))
        }
    }

    private fun isTorrentIntent(intent: Intent, uri: Uri): Boolean {
        val type = intent.type?.lowercase().orEmpty()
        if (type == "application/x-bittorrent") return true
        return uri.lastPathSegment?.lowercase()?.endsWith(".torrent") == true
    }

    private fun extractFirstUrlOrRaw(text: String): String {
        val urlMatch = Regex("""(https?://\S+|magnet:\?\S+)""", RegexOption.IGNORE_CASE).find(text)
        return urlMatch?.value ?: text
    }

    private fun copyContentTorrentToCache(uri: Uri): String {
        val dir = File(activity.cacheDir, "torrents").apply { mkdirs() }
        val displayName = queryDisplayName(uri)
            ?.replace(Regex("""[/\\:*?"<>|\u0000-\u001F]"""), "_")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { if (it.lowercase().endsWith(".torrent")) it else "$it.torrent" }
            ?: "incoming_${System.currentTimeMillis()}.torrent"
        val target = File(dir, displayName)
        activity.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { out -> input.copyTo(out) }
        } ?: error("Cannot open content URI")
        return target.absolutePath
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            activity.contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }

    override fun onListen(arguments: Any?, events: EventChannel.EventSink) {
        eventSink = events
        snapshotJob?.cancel()
        snapshotJob = scope.launch {
            coordinator.emitSnapshot()
            coordinator.snapshots.collectLatest { snap ->
                if (snap.isNotEmpty()) {
                    events.success(snap)
                }
            }
        }
    }

    override fun onCancel(arguments: Any?) {
        snapshotJob?.cancel()
        snapshotJob = null
        eventSink = null
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "probeUrl" -> {
                val url = call.argument<String>("url").orEmpty()
                val headersMap = call.argument<Map<String, String>>("headers")
                val headersJson = headersMap?.takeIf { it.isNotEmpty() }?.let { JSONObject(it).toString() }
                scope.launch {
                    runCatching { coordinator.probeUrl(url, headersJson) }
                        .onSuccess { p ->
                            result.success(
                                mapOf(
                                    "kind" to p.kind,
                                    "finalUrl" to p.finalUrl,
                                    "fileName" to p.fileName,
                                    "totalBytes" to p.totalBytes,
                                    "acceptRanges" to p.acceptRanges,
                                    "etag" to p.etag,
                                    "lastModified" to p.lastModified,
                                    "mimeType" to p.mimeType,
                                    "variants" to p.variants.map { v ->
                                        mapOf(
                                            "label" to v.label,
                                            "bandwidth" to v.bandwidth,
                                            "resolution" to v.resolution,
                                            "url" to v.url,
                                        )
                                    },
                                )
                            )
                        }
                        .onFailure { e -> result.error("PROBE_ERROR", e.message ?: "Probe failed", null) }
                }
            }

            "inspectTorrent" -> {
                val source = call.argument<String>("sourcePathOrMagnet").orEmpty()
                scope.launch {
                    runCatching { coordinator.inspectTorrent(source) }
                        .onSuccess { info ->
                            result.success(
                                mapOf(
                                    "name" to info.name,
                                    "infoHash" to info.infoHash,
                                    "totalBytes" to info.totalBytes,
                                    "files" to info.files.map { f ->
                                        mapOf(
                                            "index" to f.index,
                                            "path" to f.path,
                                            "sizeBytes" to f.sizeBytes,
                                        )
                                    },
                                )
                            )
                        }
                        .onFailure { e -> result.error("TORRENT_ERROR", e.message ?: "Failed to inspect torrent", null) }
                }
            }

            "isYtDlpUrl" -> {
                val url = call.argument<String>("url").orEmpty()
                result.success(com.goodeesh.fetchdeck.engine.YtDlpEngine.isSupportedSiteUrl(url))
            }

            "inspectYtDlp" -> {
                val url = call.argument<String>("url").orEmpty()
                val headersMap = call.argument<Map<String, String>>("headers")
                val headersJson = headersMap?.takeIf { it.isNotEmpty() }?.let { JSONObject(it).toString() }
                scope.launch {
                    runCatching { coordinator.inspectYtDlp(url, headersJson) }
                        .onSuccess { info ->
                            result.success(
                                mapOf(
                                    "title" to info.title,
                                    "uploader" to info.uploader,
                                    "durationSec" to info.durationSec,
                                    "thumbnailUrl" to info.thumbnailUrl,
                                    "webpageUrl" to info.webpageUrl,
                                    "presets" to info.presets.map { p ->
                                        mapOf(
                                            "id" to p.id,
                                            "label" to p.label,
                                            "selector" to p.selector,
                                            "isAudio" to p.isAudio,
                                            "audioFormat" to p.audioFormat,
                                            "height" to p.height,
                                        )
                                    },
                                )
                            )
                        }
                        .onFailure { e ->
                            val detail = buildString {
                                append(e.javaClass.simpleName)
                                e.message?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
                                e.cause?.message?.takeIf { it.isNotBlank() }?.let { append(" (").append(it).append(")") }
                            }
                            result.error("YTDLP_ERROR", detail, null)
                        }
                }
            }

            "getYtDlpVersion" -> {
                scope.launch {
                    result.success(coordinator.getYtDlpVersion())
                }
            }

            "updateYtDlp" -> {
                val channel = call.argument<String>("channel") ?: "STABLE"
                scope.launch {
                    runCatching { coordinator.updateYtDlp(channel) }
                        .onSuccess { (status, version) ->
                            result.success(mapOf("status" to status, "version" to version))
                        }
                        .onFailure { e ->
                            val detail = buildString {
                                append(e.javaClass.simpleName)
                                e.message?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
                                e.cause?.message?.takeIf { it.isNotBlank() }?.let { append(" (").append(it).append(")") }
                            }
                            result.error("YTDLP_UPDATE_ERROR", detail, null)
                        }
                }
            }

            "enqueueDownload" -> {
                val url = call.argument<String>("url").orEmpty()
                val variantUrl = call.argument<String>("selectedVariantUrl")
                val effectiveUrl = if (!variantUrl.isNullOrBlank()) variantUrl else url
                val kind = call.argument<String>("kind") ?: "HTTP"
                val fileName = call.argument<String>("fileName") ?: "download"
                val headersMap = call.argument<Map<String, String>>("headers")
                val headersJson = headersMap?.takeIf { it.isNotEmpty() }?.let { JSONObject(it).toString() }
                val maxConnections = call.argument<Int>("maxConnections") ?: 8
                val destinationUri = call.argument<String>("destinationUri")
                val wifiOnly = call.argument<Boolean>("wifiOnly") ?: false
                val selectedIndices = call.argument<List<Int>>("selectedFileIndices")
                val checksumExpected = call.argument<String>("checksumExpected")
                val mimeType = call.argument<String>("mimeType")
                val formatSelector = call.argument<String>("formatSelector")

                scope.launch {
                    runCatching {
                        coordinator.enqueue(
                            url = effectiveUrl,
                            kind = kind,
                            fileName = fileName,
                            headersJson = headersJson,
                            maxConnections = maxConnections,
                            destinationUri = destinationUri,
                            wifiOnly = wifiOnly,
                            selectedFileIndices = selectedIndices,
                            checksumExpected = checksumExpected,
                            mimeType = mimeType,
                            formatSelector = formatSelector,
                        )
                    }.onSuccess { id -> result.success(id) }
                        .onFailure { e -> result.error("ENQUEUE_ERROR", e.message, null) }
                }
            }

            "pause" -> {
                call.argument<String>("id")?.let { coordinator.pause(it) }
                result.success(true)
            }

            "resume" -> {
                call.argument<String>("id")?.let { coordinator.resume(it) }
                result.success(true)
            }

            "retry" -> {
                call.argument<String>("id")?.let { coordinator.retry(it) }
                result.success(true)
            }

            "cancel" -> {
                val id = call.argument<String>("id")
                val deleteFile = call.argument<Boolean>("deleteFile") ?: false
                if (id != null) coordinator.cancel(id, deleteFile)
                result.success(true)
            }

            "updateSourceUrl" -> {
                val id = call.argument<String>("id")
                val newUrl = call.argument<String>("url")
                if (!id.isNullOrBlank() && !newUrl.isNullOrBlank()) {
                    coordinator.updateSourceUrl(id, newUrl)
                }
                result.success(true)
            }

            "pauseAll" -> {
                coordinator.pauseAll()
                result.success(true)
            }

            "resumeAll" -> {
                coordinator.resumeAll()
                result.success(true)
            }

            "verifyChecksum" -> {
                val id = call.argument<String>("id").orEmpty()
                val alg = call.argument<String>("algorithm") ?: "SHA-256"
                scope.launch {
                    runCatching { coordinator.verifyChecksum(id, alg) }
                        .onSuccess { result.success(it) }
                        .onFailure { e -> result.error("CHECKSUM_ERROR", e.message, null) }
                }
            }

            "updateSettings" -> {
                val next = CoordinatorSettings(
                    maxConcurrent = call.argument<Int>("maxConcurrent") ?: 3,
                    defaultConnections = call.argument<Int>("defaultConnections") ?: 8,
                    globalSpeedLimitBps = (call.argument<Number>("globalSpeedLimitBps")?.toLong()) ?: 0L,
                    wifiOnlyDefault = call.argument<Boolean>("wifiOnlyDefault") ?: false,
                    dhtEnabled = call.argument<Boolean>("dhtEnabled") ?: true,
                    maxUploadBps = (call.argument<Number>("maxUploadBps")?.toLong()) ?: 0L,
                    seedAfterComplete = call.argument<Boolean>("seedAfterComplete") ?: false,
                )
                coordinator.updateSettings(next)
                result.success(true)
            }

            "getAllDownloads" -> {
                scope.launch {
                    result.success(coordinator.getAllAsMaps())
                }
            }

            "getPendingIntentUri" -> {
                val uri = pendingIntentUri
                pendingIntentUri = null
                result.success(uri)
            }

            "pickDownloadFolder" -> {
                if (pendingFolderResult != null) {
                    result.error("BUSY", "Folder picker already open", null)
                    return
                }
                pendingFolderResult = result
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    )
                }
                activity.startActivityForResult(intent, REQ_PICK_FOLDER)
            }

            "pickTorrentFile" -> {
                if (pendingTorrentResult != null) {
                    result.error("BUSY", "File picker already open", null)
                    return
                }
                pendingTorrentResult = result
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(
                        Intent.EXTRA_MIME_TYPES,
                        arrayOf("application/x-bittorrent", "application/octet-stream"),
                    )
                }
                activity.startActivityForResult(intent, REQ_PICK_TORRENT)
            }

            "openCompletedFile" -> {
                val id = call.argument<String>("id").orEmpty()
                scope.launch {
                    val entity = AppDatabase.get(activity.applicationContext).downloadDao().getById(id)
                    val uriStr = entity?.outputUri
                    if (uriStr.isNullOrBlank()) {
                        result.success(false)
                        return@launch
                    }
                    val ok = runCatching {
                        val uri = Uri.parse(uriStr)
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, entity.mimeType ?: "*/*")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        activity.startActivity(intent)
                        true
                    }.getOrDefault(false)
                    result.success(ok)
                }
            }

            "hasNotificationPermission" -> {
                result.success(hasNotificationPermission())
            }

            "requestNotificationPermission" -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || hasNotificationPermission()) {
                    result.success(true)
                    return
                }
                pendingNotifResult = result
                ActivityCompat.requestPermissions(
                    activity,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    REQ_NOTIF,
                )
            }

            else -> result.notImplemented()
        }
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        when (requestCode) {
            REQ_PICK_FOLDER -> {
                val res = pendingFolderResult ?: return false
                pendingFolderResult = null
                val uri = if (resultCode == Activity.RESULT_OK) data?.data else null
                if (uri != null) {
                    runCatching {
                        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        activity.contentResolver.takePersistableUriPermission(uri, flags)
                    }
                    res.success(uri.toString())
                } else {
                    res.success(null)
                }
                return true
            }
            REQ_PICK_TORRENT -> {
                val res = pendingTorrentResult ?: return false
                pendingTorrentResult = null
                val uri = if (resultCode == Activity.RESULT_OK) data?.data else null
                if (uri != null) {
                    runCatching { copyContentTorrentToCache(uri) }
                        .onSuccess { path -> res.success(path) }
                        .onFailure { e -> res.error("TORRENT_PICK_ERROR", e.message, null) }
                } else {
                    res.success(null)
                }
                return true
            }
        }
        return false
    }

    fun onRequestPermissionsResult(requestCode: Int, grantResults: IntArray): Boolean {
        if (requestCode == REQ_NOTIF) {
            val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            pendingNotifResult?.success(granted)
            pendingNotifResult = null
            return true
        }
        return false
    }

    fun dispose() {
        snapshotJob?.cancel()
        methodChannel.setMethodCallHandler(null)
        eventChannel.setStreamHandler(null)
    }
}
