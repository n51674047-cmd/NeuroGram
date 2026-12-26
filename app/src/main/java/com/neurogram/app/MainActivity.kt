package com.neurogram.app

import android.os.Bundle
import android.app.DownloadManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaRecorder
import android.media.audiofx.Visualizer
import android.media.RingtoneManager
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.provider.OpenableColumns
import android.app.Activity
import android.content.ContextWrapper
import android.os.Handler
import android.os.SystemClock
import android.os.Looper
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.remoteconfig.ConfigUpdate
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigException
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

private const val VERIFICATION_API_URL = "https://script.google.com/macros/s/AKfycby3kL3K_xlha2I2V-NATi9PktRdqnVQCILY8iK7ED_XdVnBG1iIm2ic_Ynivih32FRaAQ/exec"

private var appDarkTheme by mutableStateOf(true)
private var appMessageScale by mutableFloatStateOf(1f)

private val Bg: Color get() = if (appDarkTheme) Color(0xFF0B1220) else Color(0xFFF3F6FC)
private val Panel: Color get() = if (appDarkTheme) Color(0xFF151F30) else Color(0xFFFFFFFF)
private val Red: Color get() = if (appDarkTheme) Color(0xFFFF5364) else Color(0xFFD92D43)
private val Muted: Color get() = if (appDarkTheme) Color(0xFF9AAAC0) else Color(0xFF718096)
private val Ink: Color get() = if (appDarkTheme) Color(0xFFF0F5FF) else Color(0xFF17243A)
private val Divider: Color get() = if (appDarkTheme) Color(0xFF29364A) else Color(0xFFE3EAF4)

private fun Modifier.glassSurface(shape: Shape = RoundedCornerShape(20.dp)): Modifier =
    this.background(
        Brush.verticalGradient(listOf(
            Panel.copy(alpha = if (appDarkTheme) 0.94f else 0.88f),
            Panel.copy(alpha = if (appDarkTheme) 0.78f else 0.72f)
        )), shape
    ).border(1.dp, Color.White.copy(alpha = if (appDarkTheme) 0.10f else 0.78f), shape)

class MainActivity : ComponentActivity() {
    companion object {
        @Volatile var isAppVisible: Boolean = false
            private set
    }

    private val presenceHandler = Handler(Looper.getMainLooper())
    private var presenceRunnable: Runnable? = null
    private var authPresenceListener: FirebaseAuth.AuthStateListener? = null
    private var legacyPresenceCleanupUid: String? = null
    private var pendingNotificationChatId by mutableStateOf<String?>(null)

    // Remove the old publicly readable presence fields left by earlier versions.
    private fun cleanupLegacyPresenceFields(uid: String) {
        if (legacyPresenceCleanupUid == uid) return
        legacyPresenceCleanupUid = uid
        val profileRef = FirebaseFirestore.getInstance().collection("publicProfiles").document(uid)
        profileRef.get().addOnSuccessListener { doc ->
            if (doc.exists() && (doc.contains("online") || doc.contains("lastSeen"))) {
                profileRef.update(mapOf(
                    "online" to FieldValue.delete(),
                    "lastSeen" to FieldValue.delete()
                )).addOnFailureListener {
                    if (legacyPresenceCleanupUid == uid) legacyPresenceCleanupUid = null
                }
            }
        }.addOnFailureListener {
            if (legacyPresenceCleanupUid == uid) legacyPresenceCleanupUid = null
        }
    }

    // Heartbeats live in a separate collection; Firestore Rules decide who may read them.
    // We deliberately do not write online=false onStop because another device
    // may still be using the same account.
    private fun updatePresence() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val data = mapOf("online" to true, "lastSeen" to FieldValue.serverTimestamp())
        FirebaseFirestore.getInstance().collection("publicPresence").document(uid)
            .set(data, com.google.firebase.firestore.SetOptions.merge())
    }

    private fun startPresenceHeartbeat() {
        stopPresenceHeartbeat()
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        cleanupLegacyPresenceFields(uid)
        updatePresence()
        val task = object : Runnable {
            override fun run() {
                if (FirebaseAuth.getInstance().currentUser != null) {
                    updatePresence()
                    presenceHandler.postDelayed(this, 30_000L)
                }
            }
        }
        presenceRunnable = task
        presenceHandler.postDelayed(task, 30_000L)
    }

    private fun stopPresenceHeartbeat() {
        presenceRunnable?.let { presenceHandler.removeCallbacks(it) }
        presenceRunnable = null
    }

    override fun onStart() { super.onStart(); isAppVisible = true; startPresenceHeartbeat() }
    override fun onStop() { isAppVisible = false; stopPresenceHeartbeat(); super.onStop() }

    override fun onDestroy() {
        stopPresenceHeartbeat()
        authPresenceListener?.let { FirebaseAuth.getInstance().removeAuthStateListener(it) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingNotificationChatId = intent.getStringExtra("open_chat_id")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingNotificationChatId = intent?.getStringExtra("open_chat_id")
        authPresenceListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            if (firebaseAuth.currentUser != null) startPresenceHeartbeat() else stopPresenceHeartbeat()
        }.also { FirebaseAuth.getInstance().addAuthStateListener(it) }
        setContent {
            MaterialTheme(colorScheme = if (appDarkTheme) darkColorScheme(
                background = Bg, surface = Panel, primary = Red,
                onBackground = Ink, onSurface = Ink
            ) else lightColorScheme(
                background = Bg, surface = Panel, primary = Red,
                onBackground = Ink, onSurface = Ink
            )) { NeuroGramApp(
                openChatId = pendingNotificationChatId,
                onNotificationHandled = { pendingNotificationChatId = null }
            ) }
        }
    }
}

private data class UpdateInfo(val version: String, val apkUrl: String)

private fun createUploadMetadata(
    context: android.content.Context,
    uri: Uri,
    fallbackContentType: String
): StorageMetadata {
    val expectedPrefix = fallbackContentType.substringBefore('/')
    val detectedContentType = runCatching {
        context.contentResolver.getType(uri)
    }.getOrNull()?.takeIf { it.startsWith("$expectedPrefix/") }
    val extensionContentType = when (uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        "mp4" -> "video/mp4"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        else -> null
    }?.takeIf { it.startsWith("$expectedPrefix/") }

    return StorageMetadata.Builder()
        .setContentType(detectedContentType ?: extensionContentType ?: fallbackContentType)
        .build()
}


private const val MAX_CHAT_IMAGE_EDGE = 2048
private const val CHAT_IMAGE_JPEG_QUALITY = 88

private fun compressChatImageForUpload(
    context: android.content.Context,
    sourceUri: Uri,
    isCancelled: () -> Boolean = { false }
): Uri {
    fun ensureNotCancelled() {
        if (isCancelled()) throw CancellationException("Подготовка фото отменена")
    }

    ensureNotCancelled()
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(sourceUri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    } ?: throw IOException("Не удалось открыть фотографию")

    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        throw IOException("Не удалось определить размер фотографии")
    }
    ensureNotCancelled()

    var sampleSize = 1
    while (
        maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) >
        MAX_CHAT_IMAGE_EDGE
    ) {
        sampleSize *= 2
    }

    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    var bitmap = resolver.openInputStream(sourceUri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: throw IOException("Не удалось декодировать фотографию")

    try {
        ensureNotCancelled()
        val exif = runCatching {
            resolver.openInputStream(sourceUri)?.use { ExifInterface(it) }
        }.getOrNull()
        ensureNotCancelled()
        val rotation = exif?.rotationDegrees ?: 0
        val flipped = exif?.isFlipped ?: false

        if (rotation != 0 || flipped) {
            val transform = Matrix().apply {
                if (rotation != 0) postRotate(rotation.toFloat())
                if (flipped) postScale(-1f, 1f)
            }
            val corrected = Bitmap.createBitmap(
                bitmap, 0, 0, bitmap.width, bitmap.height, transform, true
            )
            if (corrected !== bitmap) bitmap.recycle()
            bitmap = corrected
        }

        ensureNotCancelled()
        val longestEdge = maxOf(bitmap.width, bitmap.height)
        if (longestEdge > MAX_CHAT_IMAGE_EDGE) {
            val scale = MAX_CHAT_IMAGE_EDGE.toFloat() / longestEdge.toFloat()
            val resized = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
            if (resized !== bitmap) bitmap.recycle()
            bitmap = resized
        }

        val keepsTransparency = bitmap.hasAlpha()
        val outputFormat = if (keepsTransparency) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val outputQuality = if (keepsTransparency) 100 else CHAT_IMAGE_JPEG_QUALITY
        val outputExtension = if (keepsTransparency) ".png" else ".jpg"
        val outputFile = File.createTempFile("neurogram_chat_", outputExtension, context.cacheDir)
        try {
            ensureNotCancelled()
            FileOutputStream(outputFile).use { output ->
                if (!bitmap.compress(outputFormat, outputQuality, output)) {
                    throw IOException("Не удалось сжать фотографию")
                }
                output.flush()
            }
            ensureNotCancelled()
        } catch (exception: Exception) {
            outputFile.delete()
            throw exception
        }
        return Uri.fromFile(outputFile)
    } finally {
        bitmap.recycle()
    }
}

private data class LocalMediaDetails(val name: String, val sizeBytes: Long?)

private fun readLocalMediaDetails(
    context: android.content.Context,
    uri: Uri
): LocalMediaDetails {
    var name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Файл"
    var sizeBytes: Long? = null

    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0) {
                    cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let { name = it }
                }
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    sizeBytes = cursor.getLong(sizeIndex).takeIf { it >= 0L }
                }
            }
        }
    }

    if (sizeBytes == null) {
        sizeBytes = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                descriptor.length.takeIf { it >= 0L }
            }
        }.getOrNull()
    }
    return LocalMediaDetails(name, sizeBytes)
}

private fun formatMediaSize(sizeBytes: Long?): String {
    val bytes = sizeBytes ?: return "Размер не определён"
    if (bytes < 0L) return "Размер не определён"
    if (bytes < 1024L) return "$bytes Б"
    if (bytes < 1024L * 1024L) return "${(bytes + 512L) / 1024L} КБ"
    val tenths = (bytes * 10L) / (1024L * 1024L)
    return "${tenths / 10L}.${tenths % 10L} МБ"
}

internal fun showIncomingMessageNotification(
    context: android.content.Context,
    chatId: String,
    messageId: String,
    senderName: String,
    messageText: String
) {
    val prefs = context.getSharedPreferences("neurogram_settings", android.content.Context.MODE_PRIVATE)
    if (!prefs.getBoolean("notify_enabled", true)) return
    if (Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return

    val soundEnabled = prefs.getBoolean("notify_sound", true)
    val vibrationEnabled = prefs.getBoolean("notify_vibration", true)
    val manager = context.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as NotificationManager
    val channelId = "messages_s${if (soundEnabled) 1 else 0}_v${if (vibrationEnabled) 1 else 0}"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
        val channel = NotificationChannel(channelId, "Сообщения", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Новые сообщения NeuroGram"
            enableVibration(vibrationEnabled)
            if (soundEnabled) {
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            } else {
                setSound(null, null)
            }
        }
        manager.createNotificationChannel(channel)
    }

    val launchIntent = Intent(context, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        putExtra("open_chat_id", chatId)
    }
    val pendingIntent = PendingIntent.getActivity(
        context, messageId.hashCode(), launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val preview = prefs.getBoolean("notify_preview", true)
    val text = if (preview) messageText.take(140).ifBlank { "Новое сообщение" } else "Новое сообщение"
    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Notification.Builder(context, channelId)
    } else {
        Notification.Builder(context).apply {
            setPriority(Notification.PRIORITY_HIGH)
            if (soundEnabled) setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            if (vibrationEnabled) setVibrate(longArrayOf(0, 250, 120, 250))
        }
    }
    val notification = builder
        .setSmallIcon(android.R.drawable.stat_notify_chat)
        .setContentTitle(senderName.ifBlank { "Новое сообщение" })
        .setContentText(text)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)
        .build()
    manager.notify(messageId.hashCode(), notification)
}

private fun isNewerVersion(remote: String, current: String): Boolean {
    val r = remote.split(".").map { it.toIntOrNull() ?: 0 }
    val c = current.split(".").map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(r.size, c.size)) {
        val a = r.getOrElse(i) { 0 }
        val b = c.getOrElse(i) { 0 }
        if (a != b) return a > b
    }
    return false
}

private data class ChatItem(
    val id: String,
    val title: String,
    val lastMessage: String,
    val otherUid: String,
    val isMuted: Boolean = false,
    val isBlocked: Boolean = false,
    val isGroup: Boolean = false,
    val memberCount: Int = 2,
    val avatarUrl: String = "",
    val lastActivityAt: com.google.firebase.Timestamp? = null,
    val unreadCount: Int = 0
)

private fun formatChatTimestamp(timestamp: com.google.firebase.Timestamp?): String {
    val date = timestamp?.toDate() ?: return ""
    val now = java.util.Calendar.getInstance()
    val messageDate = java.util.Calendar.getInstance().apply { time = date }
    return when {
        now.get(java.util.Calendar.YEAR) == messageDate.get(java.util.Calendar.YEAR)
            && now.get(java.util.Calendar.DAY_OF_YEAR) == messageDate.get(java.util.Calendar.DAY_OF_YEAR) ->
            java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(date)
        now.get(java.util.Calendar.YEAR) == messageDate.get(java.util.Calendar.YEAR) ->
            java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(date)
        else -> java.text.SimpleDateFormat("dd.MM.yy", java.util.Locale.getDefault()).format(date)
    }
}

internal data class MessageItem(
    val id: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val delivered: Boolean,
    val read: Boolean,
    val pending: Boolean = false,
    val createdAt: com.google.firebase.Timestamp? = null,
    val replyToId: String = "",
    val replyToText: String = "",
    val mediaUrl: String = "",
    val mediaType: String = "",
    val edited: Boolean = false,
    val reactions: Map<String, List<String>> = emptyMap(),
    val forwardedFrom: String = "",
    val mediaDurationMs: Long = 0L
)

private fun formatVoiceDuration(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0L) / 1000L
    return "%d:%02d".format(java.util.Locale.getDefault(), totalSeconds / 60L, totalSeconds % 60L)
}

@Composable
private fun NeuroGramSplash(onFinished: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(
        targetValue = if (exiting) 0f else 1f,
        animationSpec = tween(520),
        label = "splashAlpha",
        finishedListener = { if (exiting && it == 0f) onFinished() }
    )
    LaunchedEffect(Unit) {
        delay(420)
        expanded = true
        delay(1050)
        exiting = true
    }
    Box(
        Modifier.fillMaxSize().background(Bg).graphicsLayer { this.alpha = alpha },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.animateContentSize()) {
                Text("N", color = Red, fontSize = 76.sp, fontWeight = FontWeight.Black)
                AnimatedVisibility(visible = expanded, enter = expandHorizontally(tween(620)) + fadeIn(tween(500))) {
                    Text("euroGram", color = Ink, fontSize = 37.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            AnimatedVisibility(visible = expanded, enter = fadeIn(tween(450))) {
                Text("МЕССЕНДЖЕР", color = Muted, fontSize = 10.sp, letterSpacing = 4.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}


@Composable
private fun MaintenanceScreen() {
    Box(
        Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding().padding(26.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().glassSurface(RoundedCornerShape(26.dp)).padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(66.dp).background(Red.copy(alpha = 0.13f), CircleShape), contentAlignment = Alignment.Center) {
                Text("N", color = Red, fontSize = 42.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.height(22.dp))
            Text("NeuroGram", color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(18.dp))
            Text("Разработка приостановлена", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(
                "Приложение временно не функционирует. Работа над проектом приостановлена. Спасибо всем, кто поддерживал NeuroGram.",
                color = Muted, fontSize = 14.sp, lineHeight = 21.sp
            )
            Spacer(Modifier.height(20.dp))
            Text("Техническая пауза", color = Red, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun NeuroGramApp(openChatId: String?, onNotificationHandled: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) {
        generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()
    }
    var showSplash by remember { mutableStateOf(true) }
    if (showSplash) {
        NeuroGramSplash(onFinished = { showSplash = false })
        return
    }

    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("neurogram_settings", android.content.Context.MODE_PRIVATE)
        appDarkTheme = prefs.getBoolean("dark_theme", true)
        appMessageScale = prefs.getFloat("message_scale", 1f)
    }
    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseFirestore.getInstance() }
    val storage = remember { FirebaseStorage.getInstance() }
    var currentUser by remember { mutableStateOf(auth.currentUser) }
    var page by remember { mutableStateOf(if (auth.currentUser != null) "chats" else "login") }
    var previousPage by remember { mutableStateOf("chats") }
    var isRegister by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var verificationCode by remember { mutableStateOf("") }
    var awaitingEmailCode by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var selectedChatId by remember { mutableStateOf("") }
    var selectedChatTitle by remember { mutableStateOf("") }
    var selectedOtherUid by remember { mutableStateOf("") }
    var chats by remember { mutableStateOf<List<ChatItem>>(emptyList()) }
    var chatsLoadedForUid by remember { mutableStateOf<String?>(null) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var updateDownloading by remember { mutableStateOf(false) }
    var downloadedUpdateId by remember { mutableLongStateOf(-1L) }

    val remoteConfig = remember { FirebaseRemoteConfig.getInstance() }
    var announcementEnabled by remember { mutableStateOf(false) }
    var announcementTitle by remember { mutableStateOf("Разработка временно приостановлена") }
    var announcementMessage by remember { mutableStateOf("NeuroGram продолжает работать. Спасибо, что остаётесь с нами!") }
    var announcementDismissed by remember { mutableStateOf(false) }

    fun applyRemoteAnnouncement() {
        announcementEnabled = remoteConfig.getBoolean("announcement_enabled")
        announcementTitle = remoteConfig.getString("announcement_title").ifBlank { "Объявление" }
        announcementMessage = remoteConfig.getString("announcement_message")
    }

    DisposableEffect(remoteConfig) {
        val registration = remoteConfig.addOnConfigUpdateListener(object : ConfigUpdateListener {
            override fun onUpdate(configUpdate: ConfigUpdate) {
                remoteConfig.activate().addOnCompleteListener {
                    applyRemoteAnnouncement()
                }
            }

            override fun onError(error: FirebaseRemoteConfigException) {
                // Сохраняем последнее полученное объявление; приложение продолжает работать.
            }
        })
        onDispose { registration.remove() }
    }

    LaunchedEffect(remoteConfig) {
        val defaults = mapOf(
            "announcement_enabled" to false,
            "announcement_title" to "Разработка временно приостановлена",
            "announcement_message" to "NeuroGram продолжает работать. Спасибо, что остаётесь с нами!"
        )
        val settings = FirebaseRemoteConfigSettings.Builder()
            .setMinimumFetchIntervalInSeconds(0)
            .build()
        remoteConfig.setDefaultsAsync(defaults).addOnCompleteListener {
            remoteConfig.setConfigSettingsAsync(settings).addOnCompleteListener {
                remoteConfig.fetchAndActivate().addOnCompleteListener {
                    applyRemoteAnnouncement()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        thread {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("https://api.github.com/repos/n51674047-cmd/NeuroGram/releases/latest").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 12000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "NeuroGram-Android")
                }
                if (connection.responseCode in 200..299) {
                    val release = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val version = release.optString("tag_name").removePrefix("v")
                    val apk = release.optJSONArray("assets")
                    var apkUrl = ""
                    if (apk != null) for (i in 0 until apk.length()) {
                        val asset = apk.optJSONObject(i) ?: continue
                        if (asset.optString("name").endsWith(".apk", true)) {
                            apkUrl = asset.optString("browser_download_url")
                            break
                        }
                    }
                    if (version.isNotBlank() && apkUrl.isNotBlank() && isNewerVersion(version, BuildConfig.VERSION_NAME)) {
                        Handler(Looper.getMainLooper()).post { updateInfo = UpdateInfo(version, apkUrl) }
                    }
                }
            } catch (_: Exception) {
            } finally { connection?.disconnect() }
        }
    }

    fun installOrDownloadUpdate() {
        val info = updateInfo ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val manager = context.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as DownloadManager
        if (downloadedUpdateId >= 0L) {
            val query = DownloadManager.Query().setFilterById(downloadedUpdateId)
            manager.query(query).use { cursor ->
                if (cursor != null && cursor.moveToFirst() && cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL) {
                    val apkUri = manager.getUriForDownloadedFile(downloadedUpdateId)
                    if (apkUri != null) {
                        val installIntent = Intent(Intent.ACTION_VIEW).setDataAndType(apkUri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(installIntent)
                        return
                    }
                }
            }
            downloadedUpdateId = -1L
        }
        if (!updateDownloading) {
            updateDownloading = true
            val request = DownloadManager.Request(Uri.parse(info.apkUrl))
                .setTitle("NeuroGram ${info.version}")
                .setDescription("Загрузка обновления")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "NeuroGram-${info.version}.apk")
            val queuedDownloadId = manager.enqueue(request)
            downloadedUpdateId = queuedDownloadId
            thread {
                var finished = false
                while (!finished) {
                    Thread.sleep(1000)
                    val q = DownloadManager.Query().setFilterById(queuedDownloadId)
                    manager.query(q).use { cursor ->
                        if (cursor != null && cursor.moveToFirst()) {
                            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                            if (status == DownloadManager.STATUS_SUCCESSFUL || status == DownloadManager.STATUS_FAILED) {
                                finished = true
                                Handler(Looper.getMainLooper()).post {
                                    updateDownloading = false
                                    if (status == DownloadManager.STATUS_SUCCESSFUL) installOrDownloadUpdate()
                                }
                            }
                        } else finished = true
                    }
                }
                if (finished) Handler(Looper.getMainLooper()).post { updateDownloading = false }
            }
        }
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()

    // After opening an authenticated session, always land on the chat list
    // with the navigation/settings drawer closed.
    LaunchedEffect(currentUser?.uid) {
        if (currentUser != null) {
            page = "chats"
            drawerState.close()
            val notificationPrefs = context.getSharedPreferences("neurogram_settings", android.content.Context.MODE_PRIVATE)
            if (notificationPrefs.getBoolean("notify_enabled", true) &&
                Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                activity?.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7301)
            }
        }
    }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
            firebaseAuth.currentUser?.let { syncNeuroGramFcmToken(it.uid) }
            page = if (firebaseAuth.currentUser == null) "login" else if (page == "login" || page == "register") "chats" else page
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    DisposableEffect(currentUser?.uid) {
        val uid = currentUser?.uid
        if (uid == null) {
            chats = emptyList()
            chatsLoadedForUid = null
            onDispose { }
        } else {
            chatsLoadedForUid = null
            val registration = db.collection("chats")
                .whereArrayContains("members", uid)
                .addSnapshotListener { snapshot, exception ->
                    if (exception != null) {
                        error = "Не удалось загрузить чаты: ${exception.localizedMessage}"
                        chatsLoadedForUid = uid
                    } else {
                        chats = snapshot?.documents?.mapNotNull { doc ->
                            val members = doc.get("members") as? List<*> ?: emptyList<Any>()
                            val otherId = members.firstOrNull { it?.toString() != uid }?.toString()
                            val names = doc.get("memberNames") as? Map<*, *> ?: emptyMap<Any, Any>()
                            val isGroup = doc.getBoolean("isGroup") == true
                            val title = if (isGroup) doc.getString("title") ?: "Группа NeuroGram" else names[otherId]?.toString() ?: "Диалог NeuroGram"
                            val hiddenFor = doc.get("hiddenFor") as? List<*> ?: emptyList<Any>()
                            if (hiddenFor.contains(uid)) return@mapNotNull null
                            val mutedFor = doc.get("mutedFor") as? List<*> ?: emptyList<Any>()
                            val blockedBy = doc.get("blockedBy") as? List<*> ?: emptyList<Any>()
                            val unreadCounts = doc.get("unreadCounts") as? Map<*, *> ?: emptyMap<Any, Any>()
                            val unreadCount = (unreadCounts[uid] as? Number)?.toInt()?.coerceIn(0, 999999) ?: 0
                            ChatItem(doc.id, title, doc.getString("lastMessage") ?: "Нет сообщений",
                                if (isGroup) "" else otherId ?: "", mutedFor.contains(uid), blockedBy.contains(uid),
                                isGroup, members.size, doc.getString("avatarUrl") ?: "",
                                doc.getTimestamp("updatedAt") ?: doc.getTimestamp("createdAt"), unreadCount)
                        }?.sortedByDescending { it.lastActivityAt?.toDate()?.time ?: 0L } ?: emptyList()
                        chatsLoadedForUid = uid
                    }
                }
            onDispose { registration.remove() }
        }
    }

    LaunchedEffect(openChatId, currentUser?.uid, chatsLoadedForUid, chats) {
        val requestedChatId = openChatId ?: return@LaunchedEffect
        val uid = currentUser?.uid ?: return@LaunchedEffect
        if (chatsLoadedForUid != uid) return@LaunchedEffect

        val chat = chats.firstOrNull { it.id == requestedChatId }
        if (chat == null) {
            error = "Чат из уведомления недоступен или удалён"
        } else {
            selectedChatId = chat.id
            selectedChatTitle = chat.title
            selectedOtherUid = chat.otherUid
            page = "chat"
        }
        onNotificationHandled()
    }

    // Mark incoming messages as delivered as soon as this account receives
    // them in its active chat list. Read receipts remain separate and are set
    // only by ChatScreen while the conversation is open.
    val activeChatIds = chats.map { it.id }
    DisposableEffect(currentUser?.uid, activeChatIds) {
        val uid = currentUser?.uid
        if (uid == null || activeChatIds.isEmpty()) {
            onDispose { }
        } else {
            val registrations = activeChatIds.map { chatId ->
                var firstSnapshot = true
                db.collection("chats").document(chatId).collection("messages")
                    .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(100)
                    .addSnapshotListener { snapshot, exception ->
                        if (exception == null && snapshot != null) {
                            // Ignore the initial history load; notify only for messages
                            // added after the listener is already watching this chat.
                            if (firstSnapshot) {
                                firstSnapshot = false
                            } else if (chats.firstOrNull { it.id == chatId }?.isMuted != true) {
                                snapshot.documentChanges
                                    .filter { it.type == com.google.firebase.firestore.DocumentChange.Type.ADDED }
                                    .forEach { change ->
                                        val message = change.document
                                        if (message.getString("senderId") != uid && !message.metadata.hasPendingWrites() &&
                                            !(page == "chat" && selectedChatId == chatId)) {
                                            showIncomingMessageNotification(
                                                context = context,
                                                chatId = chatId,
                                                messageId = message.id,
                                                senderName = message.getString("senderName") ?: chats.firstOrNull { it.id == chatId }?.title ?: "NeuroGram",
                                                messageText = message.getString("text") ?: ""
                                            )
                                        }
                                    }
                            }
                            val undelivered = snapshot.documents.filter { message ->
                                message.getString("senderId") != uid &&
                                    message.getTimestamp("deliveredAt") == null
                            }
                            if (undelivered.isNotEmpty()) {
                                val batch = db.batch()
                                undelivered.forEach { message ->
                                    batch.update(message.reference, "deliveredAt", FieldValue.serverTimestamp())
                                }
                                batch.commit()
                            }
                        }
                    }
            }
            onDispose { registrations.forEach { it.remove() } }
        }
    }

    fun saveProfile(userId: String, userEmail: String, displayName: String, onDone: () -> Unit) {
        val safeName = displayName.ifBlank { userEmail.substringBefore("@") }
        val username = safeName.removePrefix("@").lowercase()
        val profile = mapOf("uid" to userId, "email" to userEmail.lowercase(),
            "nickname" to username, "username" to username, "usernameLower" to username)
        val usernameRef = db.collection("usernames").document(username)
        db.runTransaction { transaction ->
            val existing = transaction.get(usernameRef)
            if (existing.exists() && existing.getString("uid") != userId) {
                throw IllegalStateException("Этот username уже занят")
            }
            transaction.set(usernameRef, mapOf("uid" to userId))
            transaction.set(db.collection("users").document(userId), profile)
            transaction.set(db.collection("publicProfiles").document(userId), mapOf(
                "uid" to userId, "nickname" to username, "username" to username, "usernameLower" to username))
            null
        }.addOnSuccessListener { onDone() }.addOnFailureListener {
            loading = false; error = it.localizedMessage ?: "Не удалось сохранить username"
        }
    }

    fun submitAuth() {
        error = ""
        val cleanEmail = email.trim().lowercase()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            error = "Введи корректный адрес Gmail или другой email"
            return
        }
        if (password.length < 6) {
            error = "Пароль должен содержать минимум 6 символов"
            return
        }
        val cleanUsername = nickname.trim().removePrefix("@").lowercase()
        if (isRegister && !Regex("^[a-z0-9_]{5,20}$").matches(cleanUsername)) {
            error = "Username: 5–20 символов, латиница, цифры и _"
            return
        }
        if (isRegister) {
            if (!awaitingEmailCode) {
                loading = true
                postVerificationRequest(JSONObject().put("action", "sendCode").put("email", cleanEmail)) { ok, message ->
                    loading = false
                    if (ok) {
                        awaitingEmailCode = true
                        error = "Код отправлен на $cleanEmail"
                    } else error = message
                }
                return
            }
            if (!Regex("^\\d{4}$").matches(verificationCode)) {
                error = "Введи четырёхзначный код из письма"
                return
            }
            loading = true
            val payload = JSONObject().put("action", "verifyAndCreate")
                .put("email", cleanEmail).put("code", verificationCode).put("password", password)
            postVerificationRequest(payload) { ok, message ->
                if (!ok) {
                    loading = false
                    error = message
                } else {
                    auth.signInWithEmailAndPassword(cleanEmail, password)
                        .addOnSuccessListener { result ->
                            val user = result.user
                            if (user == null) {
                                loading = false
                                error = "Аккаунт создан, но не удалось войти. Попробуй войти вручную."
                            } else {
                                saveProfile(user.uid, cleanEmail, cleanUsername) {
                                    loading = false
                                    error = ""
                                    nickname = cleanUsername
                                    verificationCode = ""
                                    awaitingEmailCode = false
                                    page = "chats"
                                }
                            }
                        }
                        .addOnFailureListener {
                            loading = false
                            error = "Почта подтверждена и аккаунт создан. Войди вручную: ${it.localizedMessage}"
                        }
                }
            }
            return
        }
        loading = true
        auth.signInWithEmailAndPassword(cleanEmail, password)
            .addOnSuccessListener { result ->
                val signedInUser = result.user
                if (signedInUser == null) {
                    loading = false
                    error = "Firebase не вернул аккаунт"
                    return@addOnSuccessListener
                }
                val signedInUid = signedInUser.uid
                db.collection("users").document(signedInUid).get().addOnSuccessListener { profile ->
                    val existingUsername = profile?.getString("username") ?: profile?.getString("nickname")
                        ?: cleanEmail.substringBefore("@")
                    saveProfile(signedInUid, cleanEmail, existingUsername) {
                        loading = false; error = ""; nickname = existingUsername; page = "chats"
                    }
                }.addOnFailureListener { loading = false; error = "Не удалось загрузить профиль: ${it.localizedMessage}" }
            }.addOnFailureListener {
                loading = false
                error = it.localizedMessage ?: "Не удалось выполнить вход"
            }
    }

    fun resendVerificationCode() {
        val cleanEmail = email.trim().lowercase()
        loading = true
        postVerificationRequest(JSONObject().put("action", "sendCode").put("email", cleanEmail)) { ok, message ->
            loading = false
            error = if (ok) "Новый код отправлен на $cleanEmail" else message
        }
    }

    fun createGroup(groupTitle: String, rawUsernames: String) {
        val me = currentUser ?: return
        val cleanTitle = groupTitle.trim().take(40)
        val requested = rawUsernames.split(Regex("[,\\s;]+"))
            .map { it.trim().removePrefix("@").lowercase() }
            .filter { it.isNotBlank() && it != nickname.trim().removePrefix("@").lowercase() }
            .distinct().take(49)
        if (cleanTitle.isBlank()) { error = "Введи название группы"; return }
        if (requested.isEmpty()) { error = "Добавь хотя бы одного участника по username"; return }
        if (requested.any { !Regex("^[a-z0-9_]{5,20}$").matches(it) }) {
            error = "Проверь username участников"; return
        }
        loading = true
        val resolved = mutableListOf<Pair<String, String>>()
        fun resolveNext(index: Int) {
            if (index >= requested.size) {
                val members = (listOf(me.uid) + resolved.map { it.first }).distinct()
                if (members.size < 2) { loading = false; error = "В группе должно быть минимум два человека"; return }
                val names = mutableMapOf<String, String>()
                names[me.uid] = nickname.ifBlank { me.email?.substringBefore("@") ?: "Я" }
                resolved.forEach { names[it.first] = it.second }
                val chatRef = db.collection("chats").document()
                val data = mapOf(
                    "members" to members, "memberNames" to names,
                    "title" to cleanTitle, "isGroup" to true,
                    "createdBy" to me.uid, "admins" to listOf(me.uid),
                    "lastMessage" to "Группа создана",
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                chatRef.set(data).addOnSuccessListener {
                    loading = false; error = ""
                    selectedChatId = chatRef.id; selectedChatTitle = cleanTitle
                    selectedOtherUid = ""; page = "chat"
                }.addOnFailureListener {
                    loading = false; error = "Не удалось создать группу: ${it.localizedMessage}"
                }
                return
            }
            db.collection("publicProfiles").whereEqualTo("usernameLower", requested[index]).limit(1).get()
                .addOnSuccessListener { result ->
                    val profile = result.documents.firstOrNull()
                    if (profile == null) {
                        loading = false; error = "Не найден пользователь @${requested[index]}"; return@addOnSuccessListener
                    }
                    resolved.add(profile.id to (profile?.getString("displayName") ?: profile?.getString("username") ?: requested[index]))
                    resolveNext(index + 1)
                }.addOnFailureListener {
                    loading = false; error = "Ошибка поиска участников: ${it.localizedMessage}"
                }
        }
        resolveNext(0)
    }

    fun startChat(targetUsername: String) {
        val me = currentUser ?: return
        val cleanTarget = targetUsername.trim().removePrefix("@").lowercase()
        if (!Regex("^[a-z0-9_]{5,20}$").matches(cleanTarget)) {
            error = "Введи username: 5–20 символов"; return
        }
        if (cleanTarget == nickname.trim().removePrefix("@").lowercase()) {
            error = "Нельзя начать диалог с самим собой"; return
        }
        loading = true
        db.collection("publicProfiles").whereEqualTo("usernameLower", cleanTarget).limit(1).get()
            .addOnSuccessListener { result ->
                val target = result.documents.firstOrNull()
                if (target == null) {
                    loading = false
                    error = "Пользователь с таким email пока не зарегистрирован"
                    return@addOnSuccessListener
                }
                val otherId = target.id
                val otherName = target?.getString("username") ?: cleanTarget
                val myName = nickname.ifBlank { me.email?.substringBefore("@") ?: "Я" }
                val members = listOf(me.uid, otherId).sorted()
                val chatId = members.joinToString("_")
                val names = mapOf(me.uid to myName, otherId to otherName)
                val data = mapOf(
                    "members" to members,
                    "memberNames" to names,
                    "lastMessage" to "",
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "hiddenFor" to FieldValue.arrayRemove(me.uid)
                )
                db.collection("chats").document(chatId).set(data, com.google.firebase.firestore.SetOptions.merge())
                    .addOnSuccessListener {
                        loading = false
                        error = ""
                        selectedChatId = chatId
                        selectedChatTitle = otherName
                        selectedOtherUid = otherId
                        page = "chat"
                    }
                    .addOnFailureListener { loading = false; error = "Не удалось создать чат: ${it.localizedMessage}" }
            }
            .addOnFailureListener { loading = false; error = "Ошибка поиска: ${it.localizedMessage}" }
    }

    BackHandler(enabled = currentUser != null) {
        if (drawerState.isOpen) drawerScope.launch { drawerState.close() }
        else page = when (page) {
            "chat", "profile" -> "chats"
            "user_profile" -> previousPage
            "privacy", "notifications", "chat_settings", "appearance", "about" -> previousPage
            "chats" -> { activity?.finish(); "chats" }
            else -> "chats"
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = currentUser != null,
        drawerContent = {
            if (currentUser != null) {
                ModalDrawerSheet(drawerContainerColor = Panel) {
                    Spacer(Modifier.height(30.dp))
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).background(Red, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                            Text("N", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("NeuroGram", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                            Text("МЕНЮ МЕССЕНДЖЕРА", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                        }
                    }
                    HorizontalDivider(color = Divider, modifier = Modifier.padding(vertical = 10.dp))
                    Text("ОСНОВНОЕ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 6.dp))
                    NavigationDrawerItem(label = { Text("Мои чаты") }, selected = page == "chats",
                        onClick = { page = "chats"; drawerScope.launch { drawerState.close() } },
                        icon = { Text("▤", color = Red, fontSize = 19.sp) }, modifier = Modifier.padding(horizontal = 10.dp))
                    NavigationDrawerItem(label = { Text("Профиль") }, selected = page == "profile",
                        onClick = { page = "profile"; drawerScope.launch { drawerState.close() } },
                        icon = { Text("●", color = Red, fontSize = 19.sp) }, modifier = Modifier.padding(horizontal = 10.dp))
                    HorizontalDivider(color = Divider, modifier = Modifier.padding(vertical = 10.dp))
                    Text("НАСТРОЙКИ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 6.dp))
                    listOf(
                        "Приватность и безопасность" to "privacy",
                        "Уведомления" to "notifications",
                        "Чаты и данные" to "chat_settings",
                        "Оформление" to "appearance",
                        "О приложении" to "about"
                    ).forEach { (item, destination) ->
                        NavigationDrawerItem(label = { Text(item) }, selected = page == destination,
                            onClick = { previousPage = "chats"; page = destination; drawerScope.launch { drawerState.close() } },
                            icon = { Text(when(destination) { "privacy" -> "◈"; "notifications" -> "♢"; "chat_settings" -> "▣"; "appearance" -> "◐"; else -> "ⓘ" }, color = Red, fontSize = 18.sp) },
                            modifier = Modifier.padding(horizontal = 10.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Text("NeuroGram • версия ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(20.dp))
                }
            }
        }
    ) {
        Surface(Modifier.fillMaxSize(), color = Bg) {
            Box(Modifier.fillMaxSize()) {
                AnimatedContent(
                targetState = page,
                label = "screen",
                transitionSpec = {
                    (slideInVertically(animationSpec = tween(360)) { it / 18 } + fadeIn(tween(360))) togetherWith
                        (slideOutVertically(animationSpec = tween(260)) { -it / 24 } + fadeOut(tween(260)))
                }
            ) { target ->
                when (target) {
                    "login", "register" -> AuthScreen(
                        register = target == "register",
                        email = email, onEmail = { email = it },
                        password = password, onPassword = { password = it },
                        nickname = nickname, onNickname = { nickname = it },
                        error = error, loading = loading,
                        verificationCode = verificationCode, onVerificationCode = { verificationCode = it.filter(Char::isDigit).take(4) },
                        awaitingEmailCode = awaitingEmailCode,
                        onSubmit = { isRegister = target == "register"; submitAuth() },
                        onResendCode = { resendVerificationCode() },
                        onCancelCode = { awaitingEmailCode = false; verificationCode = ""; error = "" },
                        onSwitch = {
                            error = ""
                            awaitingEmailCode = false
                            verificationCode = ""
                            page = if (target == "register") "login" else "register"
                        }
                    )
                    "chats" -> ChatList(
                        userLabel = currentUser?.email ?: "Аккаунт NeuroGram",
                        chats = chats, error = error, loading = loading,
                        updateInfo = updateInfo, updateDownloading = updateDownloading,
                        onUpdate = { installOrDownloadUpdate() },
                        onAddChat = { startChat(it) },
                        onCreateGroup = { title, usernames -> createGroup(title, usernames) },
                        onOpenChat = { chat ->
                            selectedChatId = chat.id
                            selectedChatTitle = chat.title
                            selectedOtherUid = chat.otherUid
                            page = "chat"
                        },
                        onProfile = { page = "profile" },
                        onMenu = { drawerScope.launch { drawerState.open() } }
                    )
                    "privacy", "notifications", "chat_settings", "appearance", "about" ->
                        SettingsScreen(section = target, onBack = { page = previousPage })
                    "chat" -> ChatScreen(
                        chatId = selectedChatId, title = selectedChatTitle,
                        myUid = currentUser?.uid ?: "", otherUid = selectedOtherUid,
                        myName = nickname.ifBlank { currentUser?.email?.substringBefore("@") ?: "Я" },
                        db = db, storage = storage, allChats = chats,
                        onBack = { page = "chats" },
                        onViewProfile = { if (selectedOtherUid.isNotBlank()) { previousPage = "chat"; page = "user_profile" } }
                    )
                    "user_profile" -> PublicProfileScreen(
                        uid = selectedOtherUid, db = db,
                        onBack = { page = previousPage }
                    )
                    else -> ProfileScreen(
                        uid = currentUser?.uid ?: "",
                        email = currentUser?.email ?: "",
                        db = db, storage = storage,
                        onBack = { page = "chats" },
                        onSettings = { previousPage = "profile"; page = "privacy" },
                        onUsernameChanged = { nickname = it },
                        onLogout = {
                            val finishLogout = {
                                auth.signOut()
                                email = ""; password = ""; nickname = ""; error = ""
                                page = "login"
                            }
                            val uid = auth.currentUser?.uid
                            if (uid == null) finishLogout()
                            else removeNeuroGramFcmToken(uid, finishLogout)
                        }
                    )
                }
            }
                AnimatedVisibility(
                    visible = updateInfo != null,
                    modifier = Modifier.align(Alignment.TopCenter)
                        .fillMaxWidth().padding(horizontal = 16.dp)
                        .statusBarsPadding().padding(top = 8.dp),
                    enter = fadeIn(tween(220)) + slideInVertically(tween(220)),
                    exit = fadeOut(tween(180)) + slideOutVertically(tween(180))
                ) {
                    Row(
                        Modifier.fillMaxWidth().glassSurface(RoundedCornerShape(16.dp))
                            .clickable(enabled = !updateDownloading, onClick = { installOrDownloadUpdate() })
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("⬆", color = Red, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Доступно обновление ${updateInfo?.version}", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(if (updateDownloading) "Загружаем APK…" else "Нажми, чтобы скачать и установить", color = Muted, fontSize = 11.sp)
                        }
                        Text(if (updateDownloading) "…" else "Обновить", color = Red, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
                if (announcementEnabled && !announcementDismissed) {
                    AlertDialog(
                        onDismissRequest = { activity?.finishAffinity() },
                        title = {
                            Text(
                                "NeuroGram",
                                color = Ink,
                                fontWeight = FontWeight.Bold,
                                fontSize = 21.sp
                            )
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "⚠️ ${announcementTitle}",
                                    color = Ink,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp
                                )
                                if (announcementMessage.isNotBlank()) {
                                    Text(
                                        announcementMessage,
                                        color = Muted,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { activity?.finishAffinity() }) {
                                Text("Понятно", color = Red, fontWeight = FontWeight.SemiBold)
                            }
                        },
                        containerColor = Panel,
                        titleContentColor = Ink,
                        textContentColor = Muted
                    )
                }
        }
    }
}

private fun postVerificationRequest(payload: JSONObject, callback: (Boolean, String) -> Unit) {
    if (VERIFICATION_API_URL.startsWith("PASTE_")) {
        callback(false, "Сервер подтверждения ещё не подключён. Сначала разверни Apps Script и добавь его URL в приложение.")
        return
    }
    thread {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(VERIFICATION_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                instanceFollowRedirects = false
                connectTimeout = 20000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            // Apps Script ContentService responds with a redirect to a one-time
            // googleusercontent.com URL. Follow it explicitly as GET.
            if (connection.responseCode in 300..399) {
                val redirectUrl = connection.getHeaderField("Location")
                    ?: throw IllegalStateException("Сервер не вернул адрес ответа")
                connection.disconnect()
                connection = (URL(redirectUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 20000
                    readTimeout = 30000
                }
            }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val response = JSONObject(responseText.ifBlank { "{}" })
            val ok = response.optBoolean("ok", false)
            val message = response.optString("message").ifBlank { if (ok) "Готово" else "Сервер не смог выполнить запрос" }
            Handler(Looper.getMainLooper()).post { callback(ok, message) }
        } catch (e: Exception) {
            Handler(Looper.getMainLooper()).post {
                callback(false, "Не удалось связаться с сервером подтверждения: ${e.localizedMessage ?: "ошибка сети"}")
            }
        } finally {
            connection?.disconnect()
        }
    }
}

@Composable
private fun BrandHeader() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).background(Red, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Text("N", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(11.dp))
        Column {
            Text("NeuroGram", color = Ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Text("ОБЩАЙСЯ БЕЗ ГРАНИЦ", color = Muted, fontSize = 9.sp, letterSpacing = 1.1.sp)
        }
    }
}

@Composable
private fun AuthScreen(
    register: Boolean, email: String, onEmail: (String) -> Unit,
    password: String, onPassword: (String) -> Unit,
    nickname: String, onNickname: (String) -> Unit,
    verificationCode: String, onVerificationCode: (String) -> Unit,
    awaitingEmailCode: Boolean, onResendCode: () -> Unit, onCancelCode: () -> Unit,
    error: String, loading: Boolean, onSubmit: () -> Unit, onSwitch: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 25.dp), verticalArrangement = Arrangement.Center) {
        BrandHeader()
        Spacer(Modifier.height(48.dp))
        Text(if (register && awaitingEmailCode) "Подтверди почту" else if (register) "Создать аккаунт" else "С возвращением", color = Ink, fontSize = 29.sp, fontWeight = FontWeight.Bold)
        Text(if (register && awaitingEmailCode) "Мы отправили четырёхзначный код на $email" else if (register) "Присоединяйся к NeuroGram" else "Войди, чтобы продолжить общение", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp, bottom = 25.dp))
        if (register && !awaitingEmailCode) {
            AuthField(nickname, onNickname, "Username (5–20 символов)")
            Spacer(Modifier.height(12.dp))
        }
        AuthField(email, onEmail, "Электронная почта", KeyboardType.Email)
        Spacer(Modifier.height(12.dp))
        AuthField(password, onPassword, "Пароль", password = true)
        if (register && awaitingEmailCode) {
            Spacer(Modifier.height(12.dp))
            AuthField(verificationCode, onVerificationCode, "Код из письма (4 цифры)", KeyboardType.Number)
            TextButton(onClick = onResendCode, enabled = !loading) { Text("Отправить код ещё раз", color = Red) }
            TextButton(onClick = onCancelCode, enabled = !loading) { Text("Изменить данные регистрации", color = Muted) }
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFE05260), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        Spacer(Modifier.height(22.dp))
        Button(onClick = onSubmit, enabled = !loading, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Red)) {
            Text(if (loading) "Подождите…" else if (register && awaitingEmailCode) "Подтвердить и создать аккаунт" else if (register) "Получить код" else "Войти", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Text(if (register) "Уже есть аккаунт? " else "Впервые здесь? ", color = Muted, fontSize = 13.sp)
            Text(if (register) "Войти" else "Регистрация", color = Red, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onSwitch))
        }
    }
}

@Composable
private fun AuthField(
    value: String, onValue: (String) -> Unit, label: String,
    keyboard: KeyboardType = KeyboardType.Text, password: Boolean = false
) {
    OutlinedTextField(
        value = value, onValueChange = onValue, modifier = Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Red, unfocusedBorderColor = Divider,
            focusedLabelColor = Red, unfocusedLabelColor = Muted,
            cursorColor = Red, focusedTextColor = Ink, unfocusedTextColor = Ink,
            focusedContainerColor = Panel, unfocusedContainerColor = Panel
        )
    )
}

@Composable
private fun ChatList(
    userLabel: String, chats: List<ChatItem>, error: String, loading: Boolean,
    updateInfo: UpdateInfo?, updateDownloading: Boolean, onUpdate: () -> Unit,
    onAddChat: (String) -> Unit, onCreateGroup: (String, String) -> Unit,
    onOpenChat: (ChatItem) -> Unit,
    onProfile: () -> Unit, onMenu: () -> Unit
) {
    var showAdd by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var targetUsername by remember { mutableStateOf("") }
    var foundUid by remember { mutableStateOf("") }
    var foundName by remember { mutableStateOf("") }
    var foundUsername by remember { mutableStateOf("") }
    var foundAvatar by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var showGroupDialog by remember { mutableStateOf(false) }
    var groupTitle by remember { mutableStateOf("") }
    var groupUsernames by remember { mutableStateOf("") }
    LaunchedEffect(targetUsername, showAdd) {
        foundUid = ""; foundName = ""; foundUsername = ""; foundAvatar = ""
        val clean = targetUsername.trim().removePrefix("@").lowercase()
        if (!showAdd || clean.length < 2 || !Regex("^[a-z0-9_]{2,20}$").matches(clean)) {
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(300)
        FirebaseFirestore.getInstance().collection("publicProfiles")
            .whereEqualTo("usernameLower", clean).limit(1).get()
            .addOnSuccessListener { result ->
                if (showAdd && targetUsername.trim().removePrefix("@").lowercase() == clean) {
                    val doc = result.documents.firstOrNull()
                    foundUid = doc?.id ?: ""
                    foundName = doc?.getString("displayName") ?: doc?.getString("username") ?: ""
                    foundUsername = doc?.getString("username") ?: clean
                    foundAvatar = doc?.getString("avatarUrl") ?: ""
                    searching = false
                }
            }.addOnFailureListener { searching = false }
    }

    Box(Modifier.fillMaxSize().background(Bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp).padding(top = 12.dp, bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).glassSurface(RoundedCornerShape(14.dp)).clickable(onClick = onMenu), contentAlignment = Alignment.Center) {
                    Text("☰", color = Red, fontSize = 22.sp)
                }
                Spacer(Modifier.width(12.dp))
                BrandHeader()
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(42.dp).glassSurface(CircleShape).clickable(onClick = onProfile), contentAlignment = Alignment.Center) {
                    Text("●", color = Red, fontSize = 18.sp)
                }
            }
            Spacer(Modifier.height(30.dp))
            Column {
                Text("Чаты", color = Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text(userLabel, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Поиск по чатам и сообщениям", color = Muted, fontSize = 14.sp) },
                leadingIcon = { Text("⌕", color = Red, fontSize = 23.sp) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        Text("×", color = Muted, fontSize = 22.sp,
                            modifier = Modifier.clickable { searchQuery = "" }.padding(horizontal = 8.dp))
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Red, unfocusedBorderColor = Divider,
                    focusedTextColor = Ink, unfocusedTextColor = Ink,
                    focusedContainerColor = Panel, unfocusedContainerColor = Panel,
                    cursorColor = Red
                )
            )
            AnimatedVisibility(visible = showAdd, enter = fadeIn(tween(220)) + expandHorizontally(tween(260))) {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp).glassSurface(RoundedCornerShape(18.dp)).padding(13.dp).animateContentSize()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Новое сообщение", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { showGroupDialog = true }) { Text("＋ Группа", color = Red) }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = targetUsername, onValueChange = { targetUsername = it.removePrefix("@") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text("@username", color = Muted) },
                        prefix = { Text("@", color = Red) },
                        shape = RoundedCornerShape(13.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Red, unfocusedBorderColor = Divider,
                            focusedTextColor = Ink, unfocusedTextColor = Ink,
                            focusedContainerColor = Panel, unfocusedContainerColor = Panel,
                            cursorColor = Red
                        )
                    )
                    if (searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = Red)
                    AnimatedVisibility(visible = foundUid.isNotBlank(), enter = fadeIn(tween(180))) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp).clickable {
                                val chosen = targetUsername
                                showAdd = false
                                onAddChat(chosen)
                            }.padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(44.dp).background(Color(0xFFDCEEFF), CircleShape), contentAlignment = Alignment.Center) {
                                if (foundAvatar.isNotBlank()) AsyncImage(model = foundAvatar, contentDescription = "Аватар", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Text(foundName.take(1).uppercase().ifBlank { "?" }, color = Red, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(foundName.ifBlank { foundUsername }, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text("@$foundUsername", color = Muted, fontSize = 12.sp)
                            }
                            Text("›", color = Red, fontSize = 24.sp)
                        }
                    }
                    if (!searching && targetUsername.trim().removePrefix("@").length >= 2 && foundUid.isBlank()) {
                        Text("Пользователь не найден", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            if (error.isNotBlank()) Text(error, color = Color(0xFFE05260), fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = Red)
            Spacer(Modifier.height(17.dp))
            val filteredChats = chats.filter { chat ->
                searchQuery.isBlank() ||
                    chat.title.contains(searchQuery.trim(), ignoreCase = true) ||
                    chat.lastMessage.contains(searchQuery.trim(), ignoreCase = true)
            }
            if (filteredChats.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(58.dp).background(Panel, CircleShape), contentAlignment = Alignment.Center) {
                        Text("✉", color = Red, fontSize = 27.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (searchQuery.isNotBlank()) "Ничего не найдено" else "Пока нет сообщений",
                        color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (searchQuery.isNotBlank()) "Попробуй изменить запрос." else "Найди человека по username и начни диалог.",
                        color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(0.dp), contentPadding = PaddingValues(bottom = 90.dp)) {
                    items(filteredChats, key = { it.id }) { chat ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(17.dp)).clickable { onOpenChat(chat) }
                                .background(Panel.copy(alpha = 0.78f))
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(52.dp).background(Red.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
                                if (chat.avatarUrl.isNotBlank()) AsyncImage(model = chat.avatarUrl, contentDescription = "Аватар чата", modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
                                else Text(if (chat.isGroup) "👥" else chat.title.take(1).uppercase(), color = Red, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(chat.title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text((if (chat.isGroup) "${chat.memberCount} участников · " else "") + chat.lastMessage.ifBlank { "Начните переписку" }, color = Muted, fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 4.dp), maxLines = 1)
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                if (chat.lastActivityAt != null) {
                                    Text(formatChatTimestamp(chat.lastActivityAt), color = Muted, fontSize = 10.sp)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (chat.unreadCount > 0) {
                                        Box(
                                            Modifier.clip(CircleShape).background(Red).padding(horizontal = 7.dp, vertical = 3.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                if (chat.unreadCount > 99) "99+" else chat.unreadCount.toString(),
                                                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    if (chat.isMuted) Text("🔕", fontSize = 12.sp)
                                    if (chat.isBlocked) Text("Заблокирован", color = Color(0xFFE05260), fontSize = 9.sp)
                                    Text("›", color = Muted, fontSize = 22.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showGroupDialog) AlertDialog(
            onDismissRequest = { showGroupDialog = false },
            title = { Text("Новая группа", color = Ink) },
            text = {
                Column {
                    OutlinedTextField(value = groupTitle, onValueChange = { groupTitle = it.take(40) },
                        label = { Text("Название группы") }, singleLine = true)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = groupUsernames, onValueChange = { groupUsernames = it },
                        label = { Text("Username участников") }, placeholder = { Text("@user1, @user2") },
                        minLines = 2, maxLines = 4)
                    Text("Перечисли username через запятую или пробел.", color = Muted, fontSize = 11.sp,
                        modifier = Modifier.padding(top = 7.dp))
                }
            },
            confirmButton = { TextButton(onClick = {
                showGroupDialog = false
                onCreateGroup(groupTitle, groupUsernames)
                groupTitle = ""; groupUsernames = ""
            }) { Text("Создать", color = Red) } },
            dismissButton = { TextButton(onClick = { showGroupDialog = false }) { Text("Отмена", color = Muted) } },
            containerColor = Panel
        )
        FloatingActionButton(
            onClick = { showAdd = !showAdd; if (!showAdd) targetUsername = "" },
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(22.dp),
            containerColor = Red, contentColor = Color.White, shape = CircleShape
        ) { Text(if (showAdd) "×" else "+", fontSize = 28.sp, fontWeight = FontWeight.Normal) }
    }
}

@Composable
private fun MediaImageViewer(imageUrl: String, onDismiss: () -> Unit) {
    var scale by remember(imageUrl) { mutableFloatStateOf(1f) }
    var offsetX by remember(imageUrl) { mutableFloatStateOf(0f) }
    var offsetY by remember(imageUrl) { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
        ) {
            AsyncImage(
                model = imageUrl,
                contentDescription = "Фотография на весь экран",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(imageUrl) {
                        detectTapGestures(onDoubleTap = {
                            if (scale > 1.01f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                scale = 2.5f
                                offsetX = 0f
                                offsetY = 0f
                            }
                        })
                    }
                    .pointerInput(imageUrl) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val previousScale = scale
                            val nextScale = (previousScale * zoom).coerceIn(1f, 5f)
                            val scaleFactor = nextScale / previousScale
                            val centerX = size.width / 2f
                            val centerY = size.height / 2f
                            val anchoredX = offsetX + (centroid.x - centerX) * (1f - scaleFactor) + pan.x
                            val anchoredY = offsetY + (centroid.y - centerY) * (1f - scaleFactor) + pan.y
                            val maxOffsetX = size.width * (nextScale - 1f) / 2f
                            val maxOffsetY = size.height * (nextScale - 1f) / 2f

                            scale = nextScale
                            if (nextScale <= 1f) {
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                offsetX = anchoredX.coerceIn(-maxOffsetX, maxOffsetX)
                                offsetY = anchoredY.coerceIn(-maxOffsetY, maxOffsetY)
                            }
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                    }
            )

            Row(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (scale > 1.01f) {
                    TextButton(onClick = {
                        scale = 1f
                        offsetX = 0f
                        offsetY = 0f
                    }) {
                        Text("Сбросить", color = Color.White)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Закрыть", color = Color.White)
                }
            }

            Text(
                "Двойное касание или два пальца · перемещай увеличенное фото",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .navigationBarsPadding().padding(16.dp)
            )
        }
    }
}


@Composable
private fun MediaVideoViewer(videoUrl: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var volume by remember(videoUrl) { mutableFloatStateOf(1f) }
    var playbackError by remember(videoUrl) { mutableStateOf(false) }
    val player = remember(videoUrl) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(videoUrl)))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(player, lifecycleOwner) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playbackError = true
            }
        }
        var resumeAfterStop = false
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    resumeAfterStop =
                        player.playWhenReady && player.playbackState != Player.STATE_ENDED
                    player.pause()
                }
                Lifecycle.Event.ON_START -> {
                    if (resumeAfterStop) {
                        resumeAfterStop = false
                        player.play()
                    }
                }
                else -> Unit
            }
        }
        player.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            player.removeListener(listener)
            player.release()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Видеоплеер", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    "Закрыть",
                    color = Color.White,
                    modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp)
                )
            }

            AndroidView(
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        this.player = player
                        useController = true
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                update = { view ->
                    if (view.player !== player) view.player = player
                },
                onRelease = { view ->
                    if (view.player === player) view.player = null
                },
                modifier = Modifier.fillMaxWidth().weight(1f)
            )

            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Громкость", color = Color.White, fontSize = 12.sp)
                Slider(
                    value = volume,
                    onValueChange = { next ->
                        volume = next
                        player.volume = next
                    },
                    valueRange = 0f..1f,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
                Text("${(volume * 100f).toInt()}%", color = Color.White, fontSize = 12.sp)
            }

            if (playbackError) {
                Text(
                    "Не удалось воспроизвести видео. Попробуй MP4 с кодеком H.264.",
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}

// All voice-message cards share one playback slot. Starting a new message
// pauses the previous one; leaving the screen or backgrounding the app stops audio.
private object VoicePlaybackCoordinator {
    private var activePlayer: ExoPlayer? = null

    @Synchronized
    fun play(player: ExoPlayer) {
        if (activePlayer !== player) activePlayer?.pause()
        activePlayer = player
        player.play()
    }

    @Synchronized
    fun pause(player: ExoPlayer) {
        player.pause()
        if (activePlayer === player) activePlayer = null
    }

    @Synchronized
    fun clear(player: ExoPlayer) {
        if (activePlayer === player) activePlayer = null
    }

    @Synchronized
    fun release(player: ExoPlayer) {
        if (activePlayer === player) activePlayer = null
        player.release()
    }
}

private fun waveformBarsFromPcm(samples: ByteArray, barCount: Int = 36): List<Float> {
    if (samples.isEmpty()) return List(barCount) { 0.18f }
    return List(barCount) { index ->
        val start = index * samples.size / barCount
        val end = ((index + 1) * samples.size / barCount)
            .coerceAtLeast(start + 1)
            .coerceAtMost(samples.size)
        var peak = 0
        for (sampleIndex in start until end) {
            val sample = samples[sampleIndex].toInt() and 0xFF
            peak = maxOf(peak, kotlin.math.abs(sample - 128))
        }
        (peak / 128f).coerceIn(0.08f, 1f)
    }
}

@Composable
private fun VoiceMessagePlayer(audioUrl: String, durationMs: Long, mine: Boolean) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val player = remember(audioUrl) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(audioUrl)))
            prepare()
        }
    }
    var isPlaying by remember(audioUrl) { mutableStateOf(false) }
    var playbackError by remember(audioUrl) { mutableStateOf(false) }
    var positionMs by remember(audioUrl) { mutableLongStateOf(0L) }
    var totalDurationMs by remember(audioUrl) { mutableLongStateOf(durationMs.coerceAtLeast(1L)) }
    var sliderValue by remember(audioUrl) { mutableFloatStateOf(0f) }
    var waveformBars by remember(audioUrl) { mutableStateOf(List(36) { 0.18f }) }

    DisposableEffect(player, lifecycleOwner) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                isPlaying = isPlayingNow
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    player.seekTo(0L)
                    positionMs = 0L
                    sliderValue = 0f
                    isPlaying = false
                    VoicePlaybackCoordinator.clear(player)
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                playbackError = true
                isPlaying = false
                VoicePlaybackCoordinator.clear(player)
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                // Do not resume automatically when the app returns to foreground.
                VoicePlaybackCoordinator.pause(player)
            }
        }
        player.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            player.removeListener(listener)
            VoicePlaybackCoordinator.release(player)
        }
    }

    DisposableEffect(player, isPlaying) {
        var visualizer: Visualizer? = null
        val disposed = java.util.concurrent.atomic.AtomicBoolean(false)
        val mainHandler = Handler(Looper.getMainLooper())

        // Visualizer requires the microphone permission. Playback and seeking remain
        // available without it; in that case the neutral bars stay as a fallback.
        if (
            isPlaying &&
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            player.audioSessionId > 0
        ) {
            var created: Visualizer? = null
            try {
                created = Visualizer(player.audioSessionId)
                val captureRange = Visualizer.getCaptureSizeRange()
                check(captureRange.size >= 2)
                check(created.setCaptureSize(captureRange[1]) == Visualizer.SUCCESS)

                val listenerResult = created.setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            effect: Visualizer,
                            waveform: ByteArray,
                            samplingRate: Int
                        ) {
                            val bars = waveformBarsFromPcm(waveform)
                            mainHandler.post {
                                if (!disposed.get()) waveformBars = bars
                            }
                        }

                        override fun onFftDataCapture(
                            effect: Visualizer,
                            fft: ByteArray,
                            samplingRate: Int
                        ) = Unit
                    },
                    (Visualizer.getMaxCaptureRate() / 2).coerceAtLeast(1),
                    true,
                    false
                )
                check(listenerResult == Visualizer.SUCCESS)
                check(created.setEnabled(true) == Visualizer.SUCCESS)
                visualizer = created
            } catch (_: Exception) {
                runCatching { created?.release() }
            }
        }

        onDispose {
            disposed.set(true)
            visualizer?.let { effect ->
                runCatching { effect.setEnabled(false) }
                runCatching { effect.release() }
            }
        }
    }

    LaunchedEffect(player) {
        while (true) {
            val actualDuration = player.duration
            if (actualDuration > 0L) totalDurationMs = actualDuration
            positionMs = player.currentPosition.coerceAtLeast(0L)
            sliderValue = (positionMs.toFloat() / totalDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            delay(250)
        }
    }

    val playedWaveColor = if (mine) Color.White else Red
    val pendingWaveColor = if (mine) Color.White.copy(alpha = 0.32f) else Muted.copy(alpha = 0.48f)

    Column(Modifier.widthIn(max = 250.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = {
                    playbackError = false
                    if (player.isPlaying) {
                        VoicePlaybackCoordinator.pause(player)
                    } else {
                        VoicePlaybackCoordinator.play(player)
                    }
                },
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(if (isPlaying) "Ⅱ" else "▶", color = if (mine) Color.White else Red, fontSize = 19.sp)
            }
            Column(Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .pointerInput(totalDurationMs) {
                            detectTapGestures { offset ->
                                val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                val targetPosition = (fraction * totalDurationMs).toLong()
                                player.seekTo(targetPosition)
                                positionMs = targetPosition
                                sliderValue = fraction
                            }
                        },
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    waveformBars.forEachIndexed { index, amplitude ->
                        val alreadyPlayed = index.toFloat() / waveformBars.size <= sliderValue
                        Box(
                            Modifier
                                .weight(1f)
                                .height((4f + amplitude.coerceIn(0.08f, 1f) * 24f).dp)
                                .clip(CircleShape)
                                .background(if (alreadyPlayed) playedWaveColor else pendingWaveColor)
                        )
                    }
                }
                Text(
                    "${formatVoiceDuration(positionMs)} / ${formatVoiceDuration(totalDurationMs)}",
                    color = if (mine) Color.White.copy(alpha = 0.82f) else Muted,
                    fontSize = 10.sp
                )
            }
        }
        if (playbackError) {
            Text("Не удалось воспроизвести голосовое сообщение", color = if (mine) Color.White else Red, fontSize = 10.sp)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatScreen(
    chatId: String, title: String, myUid: String, otherUid: String, myName: String,
    db: FirebaseFirestore, storage: FirebaseStorage, allChats: List<ChatItem>,
    onBack: () -> Unit, onViewProfile: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var messages by remember(chatId) { mutableStateOf<List<MessageItem>>(emptyList()) }
    var draft by remember(chatId) { mutableStateOf("") }
    var error by remember(chatId) { mutableStateOf("") }
    var otherAvatar by remember(otherUid) { mutableStateOf("") }
    var otherUsername by remember(otherUid) { mutableStateOf("") }
    var otherDisplayName by remember(otherUid) { mutableStateOf("") }
    var presenceOnline by remember(otherUid) { mutableStateOf(false) }
    var presenceHidden by remember(otherUid) { mutableStateOf(false) }
    var presenceLastSeen by remember(otherUid) { mutableStateOf<com.google.firebase.Timestamp?>(null) }
    var otherTyping by remember(otherUid) { mutableStateOf(false) }
    var isGroupChat by remember(chatId) { mutableStateOf(otherUid.isBlank()) }
    var groupMemberCount by remember(chatId) { mutableIntStateOf(2) }
    var currentChatTitle by remember(chatId) { mutableStateOf(title) }
    var groupAvatarUrl by remember(chatId) { mutableStateOf("") }
    var showEditGroupDialog by remember { mutableStateOf(false) }
    var editGroupTitle by remember { mutableStateOf(title) }
    var groupMembers by remember(chatId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var groupAdmins by remember(chatId) { mutableStateOf<List<String>>(emptyList()) }
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var newMemberUsername by remember { mutableStateOf("") }
    val groupAvatarPicker = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && myUid in groupAdmins) {
            val ref = storage.reference.child("chats/$chatId/media/group_avatar_${System.currentTimeMillis()}.jpg")
            ref.putFile(uri, createUploadMetadata(context, uri, "image/jpeg")).continueWithTask { task ->
                if (!task.isSuccessful) throw task.exception ?: IllegalStateException("Ошибка загрузки")
                ref.downloadUrl
            }.addOnSuccessListener { url ->
                db.collection("chats").document(chatId).update("avatarUrl", url.toString())
                    .addOnFailureListener { error = "Не удалось сохранить фото группы: ${it.localizedMessage}" }
            }.addOnFailureListener { error = "Не удалось загрузить фото группы: ${it.localizedMessage}" }
        }
    }
    var pinnedMessageText by remember(chatId) { mutableStateOf("") }
    var pinnedMessageId by remember(chatId) { mutableStateOf("") }
    var showMembersDialog by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showBlockConfirm by remember { mutableStateOf(false) }
    var selectedMessage by remember { mutableStateOf<MessageItem?>(null) }
    var viewingImageUrl by remember(chatId) { mutableStateOf<String?>(null) }
    var viewingVideoUrl by remember(chatId) { mutableStateOf<String?>(null) }
    var replyingTo by remember(chatId) { mutableStateOf<MessageItem?>(null) }
    var highlightedMessageId by remember(chatId) { mutableStateOf("") }
    LaunchedEffect(highlightedMessageId) {
        if (highlightedMessageId.isNotBlank()) {
            delay(1400)
            highlightedMessageId = ""
        }
    }
    var editingMessageId by remember(chatId) { mutableStateOf("") }
    var showForwardDialog by remember { mutableStateOf(false) }
    var forwardingMessage by remember { mutableStateOf<MessageItem?>(null) }
    var isMuted by remember(chatId) { mutableStateOf(false) }
    var blockedBy by remember(chatId) { mutableStateOf<List<String>>(emptyList()) }
    val isBlockedByMe = blockedBy.contains(myUid)
    val isBlockedByOther = blockedBy.contains(otherUid)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val chatScope = rememberCoroutineScope()
    var uploadingMedia by remember(chatId) { mutableStateOf(false) }
    var uploadProgress by remember(chatId) { mutableFloatStateOf(0f) }
    var uploadStatus by remember(chatId) { mutableStateOf("") }
    var activeUploadTask by remember(chatId) { mutableStateOf<com.google.firebase.storage.UploadTask?>(null) }
    var activePreparationJob by remember(chatId) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var pendingMediaUri by remember(chatId) { mutableStateOf<Uri?>(null) }
    var pendingMediaType by remember(chatId) { mutableStateOf("") }
    var pendingMediaName by remember(chatId) { mutableStateOf("") }
    var pendingMediaSize by remember(chatId) { mutableStateOf<Long?>(null) }
    var uploadCancelRequested by remember(chatId) { mutableStateOf(false) }
    var isRecordingVoice by remember(chatId) { mutableStateOf(false) }
    var voiceRecorder by remember(chatId) { mutableStateOf<MediaRecorder?>(null) }
    var voiceRecordingFile by remember(chatId) { mutableStateOf<File?>(null) }
    var voiceRecordingStartedAt by remember(chatId) { mutableLongStateOf(0L) }
    var recordingElapsedMs by remember(chatId) { mutableLongStateOf(0L) }
    var pendingVoiceFile by remember(chatId) { mutableStateOf<File?>(null) }
    var pendingVoiceDurationMs by remember(chatId) { mutableLongStateOf(0L) }
    fun prepareMediaPreview(uri: Uri, mediaType: String) {
        val details = readLocalMediaDetails(context, uri)
        pendingMediaUri = uri
        pendingMediaType = mediaType
        pendingMediaName = details.name
        pendingMediaSize = details.sizeBytes
    }

    fun sendMessageContent(text: String, mediaUrl: String = "", mediaType: String = "", mediaDurationMs: Long = 0L): com.google.android.gms.tasks.Task<Void> {
        val chatRef = db.collection("chats").document(chatId)
        val messageRef = chatRef.collection("messages").document()
        val reply = replyingTo
        val preview = when (mediaType) {
            "image" -> "📷 Фото"
            "video" -> "▶ Видео"
            "audio" -> "🎙 Голосовое сообщение"
            else -> text
        }
        val batch = db.batch()
        batch.set(messageRef, mapOf(
            "senderId" to myUid, "senderName" to myName,
            "text" to text, "mediaUrl" to mediaUrl, "mediaType" to mediaType,
            "mediaDurationMs" to mediaDurationMs,
            "replyToId" to (reply?.id ?: ""),
            "replyToText" to (reply?.text?.takeIf { it.isNotBlank() } ?: reply?.let {
                when (it.mediaType) {
                    "image" -> "Фото"
                    "video" -> "Видео"
                    "audio" -> "Голосовое сообщение"
                    else -> ""
                }
            } ?: ""),
            "createdAt" to FieldValue.serverTimestamp(),
            "clientCreatedAt" to com.google.firebase.Timestamp.now(),
            "deliveredAt" to null, "readAt" to null,
            "edited" to false
        ))
        batch.update(chatRef, "lastMessage", preview, "updatedAt", FieldValue.serverTimestamp())
        return batch.commit().addOnFailureListener {
            error = "Не удалось отправить сообщение: ${it.localizedMessage}"
        }.addOnSuccessListener {
            replyingTo = null
        }
    }

    fun uploadChatMedia(
        uri: Uri,
        mediaType: String,
        temporaryUri: Uri? = null,
        statusLabel: String? = null,
        audioDurationMs: Long = 0L
    ) {
        fun cleanupTemporaryFile() {
            temporaryUri?.path?.let { File(it).delete() }
        }

        val fallbackType = when (mediaType) {
            "video" -> "video/mp4"
            "audio" -> "audio/mp4"
            else -> "image/jpeg"
        }
        val imageExtension = when (context.contentResolver.getType(uri)?.lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            else -> when (uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase()) {
                "png" -> "png"
                "webp" -> "webp"
                "heic" -> "heic"
                "heif" -> "heif"
                else -> "jpg"
            }
        }
        val fileName = when (mediaType) {
            "video" -> "video_${System.currentTimeMillis()}.mp4"
            "audio" -> "voice_${System.currentTimeMillis()}.m4a"
            else -> "image_${System.currentTimeMillis()}.$imageExtension"
        }
        val ref = storage.reference.child("chats/$chatId/media/$fileName")
        uploadingMedia = true
        uploadProgress = 0f
        uploadStatus = statusLabel ?: when (mediaType) {
            "video" -> "Загрузка видео"
            "audio" -> "Загрузка голосового сообщения"
            else -> "Загрузка фото"
        }
        uploadCancelRequested = false
        error = ""

        val task = try {
            ref.putFile(uri, createUploadMetadata(context, uri, fallbackType))
        } catch (exception: Exception) {
            cleanupTemporaryFile()
            uploadingMedia = false
            uploadProgress = 0f
            uploadStatus = ""
            error = "Не удалось начать загрузку: ${exception.localizedMessage}"
            return
        }
        activeUploadTask = task
        task.addOnProgressListener { snapshot ->
            val totalBytes = snapshot.totalByteCount
            uploadProgress = if (totalBytes > 0L) {
                (snapshot.bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else 0f
        }.addOnSuccessListener {
            activeUploadTask = null
            uploadProgress = 1f
            uploadStatus = "Подготовка сообщения…"
            ref.downloadUrl.addOnSuccessListener { downloadUrl ->
                sendMessageContent("", downloadUrl.toString(), mediaType, audioDurationMs)
                    .addOnSuccessListener {
                        cleanupTemporaryFile()
                        uploadingMedia = false
                        uploadProgress = 0f
                        uploadStatus = ""
                    }
                    .addOnFailureListener { exception ->
                        ref.delete()
                        cleanupTemporaryFile()
                        uploadingMedia = false
                        uploadProgress = 0f
                        uploadStatus = ""
                        error = "Файл загружен, но сообщение не отправлено: ${exception.localizedMessage}"
                    }
            }.addOnFailureListener { exception ->
                ref.delete()
                cleanupTemporaryFile()
                uploadingMedia = false
                uploadProgress = 0f
                uploadStatus = ""
                error = "Файл загружен, но ссылку получить не удалось: ${exception.localizedMessage}"
            }
        }.addOnFailureListener { exception ->
            val wasCancelled = uploadCancelRequested
            activeUploadTask = null
            cleanupTemporaryFile()
            uploadingMedia = false
            uploadProgress = 0f
            uploadStatus = ""
            uploadCancelRequested = false
            if (wasCancelled) ref.delete()
            error = if (wasCancelled) {
                "Загрузка отменена"
            } else {
                "Не удалось загрузить ${when (mediaType) { "video" -> "видео"; "audio" -> "голосовое сообщение"; else -> "фото" }}: ${exception.localizedMessage}"
            }
        }
    }

    fun stopVoiceRecording() {
        val recorder = voiceRecorder ?: return
        val file = voiceRecordingFile
        val elapsed = (SystemClock.elapsedRealtime() - voiceRecordingStartedAt).coerceAtLeast(0L)
        voiceRecorder = null
        voiceRecordingFile = null
        isRecordingVoice = false
        val stopResult = runCatching { recorder.stop() }
        runCatching { recorder.reset() }
        runCatching { recorder.release() }

        if (stopResult.isFailure || file == null || !file.exists() || file.length() < 1024L || elapsed < 500L) {
            file?.delete()
            error = "Запись не получилась. Попробуй записать сообщение ещё раз."
            return
        }
        pendingVoiceFile = file
        pendingVoiceDurationMs = elapsed.coerceAtMost(120_000L)
    }

    fun cancelVoiceRecording() {
        val recorder = voiceRecorder
        voiceRecorder = null
        val file = voiceRecordingFile
        voiceRecordingFile = null
        isRecordingVoice = false
        if (recorder != null) {
            runCatching { recorder.stop() }
            runCatching { recorder.reset() }
            runCatching { recorder.release() }
        }
        file?.delete()
        recordingElapsedMs = 0L
    }

    fun startVoiceRecording() {
        if (uploadingMedia || isRecordingVoice || pendingVoiceFile != null || pendingMediaUri != null) return
        val file = File(context.cacheDir, "voice_${chatId}_${System.currentTimeMillis()}.m4a")
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(64_000)
            recorder.setAudioSamplingRate(44_100)
            recorder.setMaxDuration(120_000)
            recorder.setOutputFile(file.absolutePath)
            recorder.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stopVoiceRecording()
            }
            recorder.prepare()
            recorder.start()
            voiceRecorder = recorder
            voiceRecordingFile = file
            voiceRecordingStartedAt = SystemClock.elapsedRealtime()
            recordingElapsedMs = 0L
            isRecordingVoice = true
            error = ""
        } catch (exception: Exception) {
            runCatching { recorder.reset() }
            runCatching { recorder.release() }
            file.delete()
            error = "Не удалось начать запись: ${exception.localizedMessage}"
        }
    }

    val voicePermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceRecording()
        else error = "Для записи голосовых сообщений нужен доступ к микрофону."
    }

    val imagePicker = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) prepareMediaPreview(uri, "image")
    }
    val videoPicker = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) prepareMediaPreview(uri, "video")
    }

    LaunchedEffect(isRecordingVoice, voiceRecordingStartedAt) {
        while (isRecordingVoice) {
            recordingElapsedMs = (SystemClock.elapsedRealtime() - voiceRecordingStartedAt).coerceAtLeast(0L)
            delay(250)
        }
        recordingElapsedMs = 0L
    }

    DisposableEffect(chatId) {
        onDispose {
            voiceRecorder?.let { recorder ->
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
            }
            voiceRecordingFile?.delete()
            pendingVoiceFile?.delete()
        }
    }

    DisposableEffect(lifecycleOwner, chatId, isRecordingVoice) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && isRecordingVoice) {
                cancelVoiceRecording()
                error = "Запись отменена: приложение свёрнуто."
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(otherUid, presenceHidden) {
        if (otherUid.isBlank()) {
            onDispose { }
        } else {
            val profileListener = db.collection("publicProfiles").document(otherUid)
                .addSnapshotListener { doc, exception ->
                    if (exception == null && doc != null && doc.exists()) {
                        otherAvatar = doc.getString("avatarUrl") ?: ""
                        otherUsername = doc.getString("username") ?: doc.getString("nickname") ?: ""
                        otherDisplayName = doc.getString("displayName") ?: otherUsername
                        presenceHidden = doc.getBoolean("showOnlineStatus") == false
                        if (presenceHidden) {
                            presenceLastSeen = null
                            presenceOnline = false
                        }
                    }
                }
            val presenceListener = if (presenceHidden) null else {
                db.collection("publicPresence").document(otherUid)
                    .addSnapshotListener { doc, exception ->
                        if (exception == null && doc != null && doc.exists() && !presenceHidden) {
                            presenceLastSeen = doc.getTimestamp("lastSeen")
                            val fresh = presenceLastSeen?.toDate()?.let {
                                System.currentTimeMillis() - it.time < 90_000L
                            } == true
                            presenceOnline = doc.getBoolean("online") == true && fresh
                        }
                    }
            }
            onDispose {
                profileListener.remove()
                presenceListener?.remove()
            }
        }
    }

    DisposableEffect(chatId) {
        val chatRef = db.collection("chats").document(chatId)
        var firstMessageSnapshot = true
        val seenIncomingMessageIds = mutableSetOf<String>()
        val chatListener = chatRef.addSnapshotListener { doc, exception ->
            if (exception == null && doc != null && doc.exists()) {
                isGroupChat = doc.getBoolean("isGroup") == true
                groupMemberCount = (doc.get("members") as? List<*>)?.size ?: 2
                currentChatTitle = doc.getString("title") ?: title
                groupAvatarUrl = doc.getString("avatarUrl") ?: ""
                val names = doc.get("memberNames") as? Map<*, *> ?: emptyMap<Any, Any>()
                groupMembers = names.mapNotNull { (key, value) -> key?.toString()?.let { it to (value?.toString() ?: it) } }.toMap()
                groupAdmins = (doc.get("admins") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                pinnedMessageText = doc.getString("pinnedMessageText") ?: ""
                pinnedMessageId = doc.getString("pinnedMessageId") ?: ""
                val mutedFor = doc.get("mutedFor") as? List<*> ?: emptyList<Any>()
                isMuted = mutedFor.contains(myUid)
                blockedBy = (doc.get("blockedBy") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                val typingAt = doc.get("typingAt") as? Map<*, *> ?: emptyMap<Any, Any>()
                val typingTime = typingAt[otherUid] as? com.google.firebase.Timestamp
                otherTyping = typingTime?.toDate()?.let { System.currentTimeMillis() - it.time < 6500L } == true
            }
        }
        val listener = chatRef.collection("messages").orderBy("createdAt")
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snapshot, messageException ->
                if (messageException != null) error = "Не удалось загрузить сообщения: ${messageException.localizedMessage}"
                else {
                    val docs = snapshot?.documents ?: emptyList()
                    messages = docs.map { doc ->
                        val reactionsRaw = doc.get("reactions") as? Map<*, *> ?: emptyMap<Any, Any>()
                        val reactions = reactionsRaw.mapNotNull { (key, value) ->
                            val users = (value as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                            key?.toString()?.let { it to users }
                        }.toMap()
                        MessageItem(doc.id, doc.getString("senderId") ?: "", doc.getString("senderName") ?: "Пользователь", doc.getString("text") ?: "", doc.getTimestamp("deliveredAt") != null, doc.getTimestamp("readAt") != null, doc.metadata.hasPendingWrites(), doc.getTimestamp("createdAt") ?: doc.getTimestamp("clientCreatedAt"), doc.getString("replyToId") ?: "", doc.getString("replyToText") ?: "", doc.getString("mediaUrl") ?: "", doc.getString("mediaType") ?: "", doc.getBoolean("edited") == true, reactions, doc.getString("forwardedFrom") ?: "", doc.getLong("mediaDurationMs") ?: 0L)
                    }
                    val newIncomingMessages = docs.filter { doc ->
                        doc.getString("senderId") != myUid && seenIncomingMessageIds.add(doc.id)
                    }
                    val resetUnreadState = firstMessageSnapshot || newIncomingMessages.isNotEmpty()
                    firstMessageSnapshot = false
                    val batch = db.batch()
                    var changed = false
                    if (resetUnreadState) {
                        batch.update(chatRef, mapOf(
                            "unreadCounts.$myUid" to 0,
                            "lastReadAt.$myUid" to FieldValue.serverTimestamp()
                        ))
                        changed = true
                    }
                    // Opening/keeping this chat visible means incoming messages are
                    // both delivered and read. Apply both timestamps from the live
                    // snapshot so receipts also work for messages arriving later.
                    val allowReadReceipts = context.getSharedPreferences("neurogram_settings", android.content.Context.MODE_PRIVATE)
                        .getBoolean("privacy_read_receipts", true)
                    docs.filter {
                        it.getString("senderId") != myUid &&
                            (it.getTimestamp("deliveredAt") == null || (allowReadReceipts && it.getTimestamp("readAt") == null))
                    }.forEach { doc ->
                        val updates = mutableMapOf<String, Any>()
                        if (doc.getTimestamp("deliveredAt") == null) updates["deliveredAt"] = FieldValue.serverTimestamp()
                        if (allowReadReceipts && doc.getTimestamp("readAt") == null) updates["readAt"] = FieldValue.serverTimestamp()
                        if (updates.isNotEmpty()) { batch.update(doc.reference, updates); changed = true }
                    }
                    if (changed) batch.commit()
                }
            }
        onDispose {
            chatListener.remove()
            listener.remove()
            chatRef.update("typingAt.$myUid", FieldValue.delete())
        }
    }

    LaunchedEffect(draft.isNotBlank(), chatId) {
        val chatRef = db.collection("chats").document(chatId)
        if (draft.isBlank()) {
            chatRef.update("typingAt.$myUid", FieldValue.delete())
        } else {
            while (true) {
                chatRef.update("typingAt.$myUid", FieldValue.serverTimestamp())
                delay(2500)
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            val layoutInfo = listState.layoutInfo
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val isNearLatestMessage = layoutInfo.totalItemsCount == 0 ||
                lastVisibleIndex >= layoutInfo.totalItemsCount - 2

            // Follow new messages only while the user is already near the bottom.
            // This also prevents a future history-page prepend from forcing a jump.
            if (isNearLatestMessage) {
                val stickyDateCount = messages.map { message ->
                    message.createdAt?.toDate()?.let {
                        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(it)
                    } ?: "unknown"
                }.distinct().size
                listState.animateScrollToItem((messages.size + stickyDateCount - 1).coerceAtLeast(0))
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().imePadding().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().glassSurface(RoundedCornerShape(20.dp)).padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = Red, fontSize = 27.sp, modifier = Modifier.clickable(onClick = onBack).padding(horizontal = 5.dp))
            Box(Modifier.size(38.dp).background(Color(0xFFDCEEFF), CircleShape), contentAlignment = Alignment.Center) {
                if (isGroupChat && groupAvatarUrl.isNotBlank()) AsyncImage(model = groupAvatarUrl, contentDescription = "Фото группы", modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
                else if (!isGroupChat && otherAvatar.isNotBlank()) AsyncImage(model = otherAvatar, contentDescription = "Аватар собеседника", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Text(if (isGroupChat) "👥" else (otherUsername.ifBlank { title }).take(1).uppercase(), color = Red, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f).clickable(enabled = !isGroupChat, onClick = onViewProfile)) {
                Text(if (isGroupChat) currentChatTitle else otherDisplayName.ifBlank { otherUsername.ifBlank { title } }, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                val status = if (presenceHidden) "Статус скрыт" else if (presenceOnline) "В сети" else presenceLastSeen?.toDate()?.let { date ->
                    val now = java.util.Calendar.getInstance()
                    val then = java.util.Calendar.getInstance().apply { time = date }
                    val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(date)
                    if (now.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) &&
                        now.get(java.util.Calendar.DAY_OF_YEAR) == then.get(java.util.Calendar.DAY_OF_YEAR))
                        "Был(а) сегодня в " + time
                    else "Был(а) " + java.text.SimpleDateFormat("dd.MM.yyyy в HH:mm", java.util.Locale.getDefault()).format(date)
                } ?: "Не в сети"
                Text(
                    if (isGroupChat) "Группа · $groupMemberCount участников" else if (otherTyping) "••• печатает" else status,
                    color = if (otherTyping) Red else if (presenceOnline) Color(0xFF2EAD68) else Muted,
                    fontSize = 10.sp, maxLines = 1
                )
            }
            Box {
                Text("⋮", color = Red, fontSize = 22.sp, modifier = Modifier.clickable { menuExpanded = true }.padding(horizontal = 7.dp, vertical = 4.dp))
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(if (isMuted) "Включить уведомления" else "Выключить уведомления") },
                        onClick = {
                            menuExpanded = false
                            val field = if (isMuted) FieldValue.arrayRemove(myUid) else FieldValue.arrayUnion(myUid)
                            db.collection("chats").document(chatId).update("mutedFor", field)
                                .addOnFailureListener { error = "Не удалось изменить уведомления: ${it.localizedMessage}" }
                        }
                    )
                    if (isGroupChat && myUid in groupAdmins) DropdownMenuItem(
                        text = { Text("Настройки группы") },
                        onClick = { menuExpanded = false; editGroupTitle = currentChatTitle; showEditGroupDialog = true }
                    )
                    if (isGroupChat) DropdownMenuItem(
                        text = { Text("Участники группы") },
                        onClick = { menuExpanded = false; showMembersDialog = true }
                    )
                    if (isGroupChat) DropdownMenuItem(
                        text = { Text("Покинуть группу", color = Color(0xFFE05260)) },
                        onClick = {
                            menuExpanded = false
                            db.collection("chats").document(chatId).update("members", FieldValue.arrayRemove(myUid), "hiddenFor", FieldValue.arrayUnion(myUid))
                                .addOnSuccessListener { onBack() }
                                .addOnFailureListener { error = "Не удалось покинуть группу: ${it.localizedMessage}" }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Удалить чат", color = Color(0xFFE05260)) },
                        onClick = { menuExpanded = false; showDeleteConfirm = true }
                    )
                    if (!isGroupChat) DropdownMenuItem(
                        text = { Text(if (isBlockedByMe) "Разблокировать" else "Заблокировать", color = if (isBlockedByMe) Ink else Color(0xFFE05260)) },
                        onClick = { menuExpanded = false; if (isBlockedByMe) db.collection("chats").document(chatId).update("blockedBy", FieldValue.arrayRemove(myUid)) else showBlockConfirm = true }
                    )
                }
            }
        }
        if (isBlockedByMe) {
            Text("Вы заблокировали этого пользователя. Отправка сообщений отключена.", color = Color(0xFFE05260), fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(10.dp))
        } else if (isBlockedByOther) {
            Text("Этот пользователь ограничил переписку.", color = Muted, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(10.dp))
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFE05260), fontSize = 12.sp)
        if (uploadingMedia) Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("$uploadStatus · ${(uploadProgress * 100).toInt()}%", color = Muted, fontSize = 11.sp)
                if (activeUploadTask == null) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        color = Red
                    )
                } else {
                    LinearProgressIndicator(
                        progress = uploadProgress,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        color = Red
                    )
                }
            }
            if (activeUploadTask != null || activePreparationJob != null) TextButton(onClick = {
                val task = activeUploadTask
                if (task != null) {
                    uploadCancelRequested = true
                    if (task.cancel()) {
                        uploadStatus = "Отмена загрузки…"
                    } else {
                        uploadCancelRequested = false
                        uploadStatus = "Завершение загрузки…"
                    }
                } else {
                    uploadCancelRequested = true
                    uploadStatus = "Отмена подготовки…"
                    activePreparationJob?.cancel()
                }
            }) {
                Text("Отмена", color = Red)
            }
        }
        if (pinnedMessageText.isNotBlank()) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).clickable {
                val groupedIds = messages.groupBy { message ->
                    message.createdAt?.toDate()?.let {
                        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(it)
                    } ?: "unknown"
                }.values.map { dayMessages -> dayMessages.map { it.id } }
                val target = buildMessageAnchorTargets(groupedIds)
                    .firstOrNull { it.messageId == pinnedMessageId }
                if (target != null) {
                    chatScope.launch { listState.animateScrollToItem(target.lazyListIndex) }
                } else {
                    error = "Закреплённое сообщение отсутствует в загруженной истории."
                }
            }.padding(11.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Text("📌", color = Red)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("Закреплённое сообщение", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(pinnedMessageText, color = Ink, fontSize = 12.sp, maxLines = 1)
            }
        }
        val groupedMessages = messages.groupBy { message ->
            message.createdAt?.toDate()?.let {
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(it)
            } ?: "unknown"
        }.toList()

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            groupedMessages.forEach { (dateKey, dayMessages) ->
                stickyHeader(key = "date-$dateKey") {
                    Box(
                        Modifier.fillMaxWidth().background(Bg.copy(alpha = 0.96f)).padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (dateKey == "unknown") "Дата неизвестна" else
                                java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale("ru")).format(
                                    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).parse(dateKey)!!
                                ),
                            color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.background(Panel, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
                items(dayMessages, key = { it.id }) { message ->
                    val mine = message.senderId == myUid
                    val timeLabel = message.createdAt?.toDate()?.let {
                        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(it)
                    } ?: if (message.pending) "…" else "--:--"
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 8 }
                    ) {
                        Column(
                            Modifier.fillMaxWidth().animateContentSize(),
                            horizontalAlignment = if (mine) Alignment.End else Alignment.Start
                        ) {
                            if (isGroupChat && !mine) Text(message.senderName, color = Red, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                            Row(
                                modifier = Modifier.widthIn(max = 310.dp)
                                    .then(if (mine) Modifier.background(Red, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 5.dp)) else Modifier.glassSurface(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 5.dp, bottomEnd = 18.dp)))
                                    .then(if (highlightedMessageId == message.id) Modifier.border(2.dp, Color(0xFFFFC857), RoundedCornerShape(18.dp)) else Modifier)
                                    .combinedClickable(onClick = {}, onLongClick = { selectedMessage = message })
                                    .padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 7.dp)
                                    .animateContentSize(),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Column(Modifier.weight(1f, fill = false)) {
                                    if (message.forwardedFrom.isNotBlank()) Text("↗ Переслано от ${message.forwardedFrom}", color = if (mine) Color.White.copy(alpha = 0.78f) else Red, fontSize = 10.sp)
                                    if (message.replyToText.isNotBlank()) {
                                        Text("↪ ${message.replyToText.take(90)}", color = if (mine) Color.White.copy(alpha = 0.78f) else Red,
                                            fontSize = 11.sp, maxLines = 2,
                                            modifier = Modifier.padding(bottom = 4.dp).clickable {
                                                val target = messages.firstOrNull { it.id == message.replyToId }
                                                if (target == null) {
                                                    error = "Исходное сообщение недоступно в загруженной истории."
                                                } else {
                                                    val targetDateKey = target.createdAt?.toDate()?.let {
                                                        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(it)
                                                    } ?: "unknown"
                                                    val targetGroup = groupedMessages.indexOfFirst { it.first == targetDateKey }
                                                    if (targetGroup >= 0) {
                                                        val targetDay = groupedMessages[targetGroup].second
                                                        val targetWithinDay = targetDay.indexOfFirst { it.id == target.id }
                                                        if (targetWithinDay >= 0) {
                                                            val lazyIndex = groupedMessages.take(targetGroup).sumOf { 1 + it.second.size } + 1 + targetWithinDay
                                                            chatScope.launch {
                                                                listState.animateScrollToItem(lazyIndex)
                                                                highlightedMessageId = target.id
                                                            }
                                                        } else {
                                                            error = "Исходное сообщение не найдено в текущей истории."
                                                        }
                                                    } else {
                                                        error = "Исходное сообщение не найдено в текущей истории."
                                                    }
                                                }
                                            })
                                    }
                                    if (message.mediaType == "image" && message.mediaUrl.isNotBlank()) {
                                        AsyncImage(model = message.mediaUrl, contentDescription = "Фото в сообщении",
                                            modifier = Modifier.widthIn(max = 230.dp).heightIn(max = 230.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { viewingImageUrl = message.mediaUrl },
                                            contentScale = ContentScale.Crop)
                                    } else if (message.mediaType == "video" && message.mediaUrl.isNotBlank()) {
                                        Text(
                                            "▶ Смотреть видео",
                                            color = if (mine) Color.White else Red,
                                            modifier = Modifier.clickable {
                                                viewingVideoUrl = message.mediaUrl
                                            }.padding(vertical = 8.dp)
                                        )
                                    } else if (message.mediaType == "audio" && message.mediaUrl.isNotBlank()) {
                                        VoiceMessagePlayer(message.mediaUrl, message.mediaDurationMs, mine)
                                    }
                                    if (message.text.isNotBlank()) Text(
                                        message.text + if (message.edited) "  (изменено)" else "",
                                        color = if (mine) Color.White else Ink,
                                        fontSize = 14.sp * appMessageScale
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    timeLabel,
                                    color = if (mine) Color.White.copy(alpha = 0.72f) else Muted,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(bottom = 1.dp)
                                )
                                if (mine) {
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        when {
                                            message.pending -> "◷"
                                            message.read || message.delivered -> "✓✓"
                                            else -> "✓"
                                        },
                                        color = when {
                                            message.pending -> Color.White.copy(alpha = 0.72f)
                                            message.read -> Color(0xFF64B5F6)
                                            else -> Color.White.copy(alpha = 0.78f)
                                        },
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            if (message.reactions.isNotEmpty()) {
                                Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    message.reactions.forEach { (emoji, users) ->
                                        Text("$emoji ${users.size}", color = Ink, fontSize = 11.sp,
                                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Panel).clickable {
                                                db.collection("chats").document(chatId).collection("messages").document(message.id)
                                                    .update("reactions.$emoji", FieldValue.arrayUnion(myUid))
                                            }.padding(horizontal = 7.dp, vertical = 3.dp))
                                    }
                                }
                            }
                            Text("⋯", color = Muted, fontSize = 13.sp,
                                modifier = Modifier.clickable { selectedMessage = message }.padding(horizontal = 7.dp, vertical = 2.dp))
                        }
                    }
                }
            }
        }
        if (replyingTo != null || editingMessageId.isNotBlank()) Row(
            Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(12.dp)).background(Panel).padding(9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (editingMessageId.isNotBlank()) "Редактирование" else "Ответ на сообщение", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(if (editingMessageId.isNotBlank()) "Измени текст и отправь" else replyingTo?.text?.ifBlank { "Медиа" } ?: "",
                    color = Muted, fontSize = 12.sp, maxLines = 1)
            }
            Text("×", color = Muted, modifier = Modifier.clickable {
                replyingTo = null; editingMessageId = ""; draft = ""
            }.padding(6.dp))
        }
        Row(
            Modifier.fillMaxWidth().align(Alignment.CenterHorizontally)
                .glassSurface(RoundedCornerShape(24.dp)).padding(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val mediaActionsEnabled = !uploadingMedia && !isRecordingVoice && pendingVoiceFile == null
            Text("▧", color = Red, fontSize = 21.sp, modifier = Modifier.clickable(enabled = mediaActionsEnabled) { imagePicker.launch("image/*") }.padding(horizontal = 7.dp))
            Text("▶", color = Red, fontSize = 17.sp, modifier = Modifier.clickable(enabled = mediaActionsEnabled) { videoPicker.launch("video/*") }.padding(horizontal = 5.dp))
            if (isRecordingVoice) {
                Text("● ${formatVoiceDuration(recordingElapsedMs)}", color = Red, fontSize = 12.sp)
                TextButton(onClick = { stopVoiceRecording() }) { Text("Готово", color = Red) }
                TextButton(onClick = { cancelVoiceRecording() }) { Text("×", color = Muted) }
            } else {
                Text(
                    "🎙",
                    color = Red,
                    fontSize = 19.sp,
                    modifier = Modifier.clickable(enabled = mediaActionsEnabled && pendingMediaUri == null) {
                        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            startVoiceRecording()
                        } else {
                            voicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }.padding(horizontal = 5.dp)
                )
            }
            OutlinedTextField(
                value = draft, onValueChange = { draft = it },
                modifier = Modifier.weight(1f), placeholder = { Text(if (editingMessageId.isNotBlank()) "Изменить сообщение…" else "Сообщение…", color = Muted) },
                shape = RoundedCornerShape(17.dp), maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = Ink, unfocusedTextColor = Ink, cursorColor = Red,
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent
                )
            )
            Spacer(Modifier.width(4.dp))
            Button(
                onClick = {
                    val text = draft.trim()
                    if (editingMessageId.isNotBlank()) {
                        db.collection("chats").document(chatId).collection("messages").document(editingMessageId)
                            .update(mapOf("text" to text, "edited" to true, "editedAt" to FieldValue.serverTimestamp()))
                            .addOnFailureListener { error = "Не удалось изменить сообщение: ${it.localizedMessage}" }
                        editingMessageId = ""; draft = ""
                    } else if (text.isNotEmpty() && !isBlockedByMe && !isBlockedByOther) {
                        draft = ""
                        sendMessageContent(text)
                    }
                },
                enabled = (draft.isNotBlank() || editingMessageId.isNotBlank()) && !isBlockedByMe && !isBlockedByOther && !uploadingMedia && !isRecordingVoice && pendingVoiceFile == null,
                colors = ButtonDefaults.buttonColors(containerColor = Red),
                shape = CircleShape, contentPadding = PaddingValues(14.dp)
            ) { Text(if (editingMessageId.isNotBlank()) "✓" else if (uploadingMedia) "…" else "➤", color = Color.White) }
        }
    }

    if (showDeleteConfirm) AlertDialog(
        onDismissRequest = { showDeleteConfirm = false },
        title = { Text("Удалить чат?", color = Ink) },
        text = { Text("Чат исчезнет из вашего списка. У собеседника он останется.", color = Muted) },
        confirmButton = {
            TextButton(onClick = {
                showDeleteConfirm = false
                db.collection("chats").document(chatId).update("hiddenFor", FieldValue.arrayUnion(myUid))
                    .addOnSuccessListener { onBack() }
                    .addOnFailureListener { error = "Не удалось удалить чат: ${it.localizedMessage}" }
            }) { Text("Удалить", color = Color(0xFFE05260)) }
        },
        dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Отмена", color = Muted) } },
        containerColor = Panel
    )

    selectedMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { selectedMessage = null },
            title = { Text("Действия с сообщением", color = Ink) },
            text = {
                Column {
                    TextButton(onClick = { replyingTo = message; selectedMessage = null }) { Text("↩ Ответить", color = Red) }
                    TextButton(onClick = {
                        db.collection("chats").document(chatId).collection("messages").document(message.id)
                            .update("reactions.👍", FieldValue.arrayUnion(myUid))
                        selectedMessage = null
                    }) { Text("👍 Поставить реакцию", color = Red) }
                    TextButton(onClick = {
                        db.collection("chats").document(chatId).update(
                            mapOf("pinnedMessageId" to message.id,
                                "pinnedMessageText" to (message.text.ifBlank {
                                    when (message.mediaType) {
                                        "image" -> "Фото"
                                        "video" -> "Видео"
                                        "audio" -> "Голосовое сообщение"
                                        else -> ""
                                    }
                                }))
                        )
                        selectedMessage = null
                    }) { Text("📌 Закрепить", color = Red) }
                    TextButton(onClick = {
                        forwardingMessage = message
                        showForwardDialog = true
                        selectedMessage = null
                    }) { Text("↗ Переслать", color = Red) }
                    if (message.senderId == myUid) {
                        TextButton(onClick = {
                            draft = message.text
                            editingMessageId = message.id
                            selectedMessage = null
                        }) { Text("✎ Изменить", color = Red) }
                        TextButton(onClick = {
                            db.collection("chats").document(chatId).collection("messages").document(message.id).delete()
                                .addOnFailureListener { error = "Не удалось удалить сообщение: ${it.localizedMessage}" }
                            selectedMessage = null
                        }) { Text("Удалить сообщение", color = Color(0xFFE05260)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedMessage = null }) { Text("Закрыть", color = Muted) } },
            containerColor = Panel
        )
    }

    if (showForwardDialog && forwardingMessage != null) AlertDialog(
        onDismissRequest = { showForwardDialog = false; forwardingMessage = null },
        title = { Text("Переслать в чат", color = Ink) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                val targets = allChats.filter { it.id != chatId }
                if (targets.isEmpty()) Text("Нет других чатов для пересылки.", color = Muted)
                targets.forEach { target ->
                    TextButton(onClick = {
                        val source = forwardingMessage!!
                        val ref = db.collection("chats").document(target.id)
                        val messageRef = ref.collection("messages").document()
                        val preview = source.text.ifBlank {
                            when (source.mediaType) {
                                "image" -> "📷 Фото"
                                "video" -> "▶ Видео"
                                "audio" -> "🎙 Голосовое сообщение"
                                else -> ""
                            }
                        }
                        messageRef.set(mapOf(
                            "senderId" to myUid, "senderName" to myName, "text" to source.text,
                            "mediaUrl" to source.mediaUrl, "mediaType" to source.mediaType,
                            "mediaDurationMs" to source.mediaDurationMs,
                            "forwardedFrom" to source.senderName,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "clientCreatedAt" to com.google.firebase.Timestamp.now(),
                            "deliveredAt" to null, "readAt" to null
                        )).addOnSuccessListener {
                            ref.update("lastMessage", "↗ $preview", "updatedAt", FieldValue.serverTimestamp())
                        }.addOnFailureListener { error = "Не удалось переслать: ${it.localizedMessage}" }
                        showForwardDialog = false; forwardingMessage = null
                    }) { Text(target.title, color = Ink) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showForwardDialog = false; forwardingMessage = null }) { Text("Отмена", color = Muted) } },
        containerColor = Panel
    )

    if (showMembersDialog && isGroupChat) AlertDialog(
        onDismissRequest = { showMembersDialog = false },
        title = { Text("Участники группы · ${groupMembers.size}", color = Ink) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                groupMembers.forEach { (memberUid, memberName) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(memberName, color = Ink, modifier = Modifier.weight(1f))
                        if (myUid in groupAdmins && memberUid != myUid) TextButton(onClick = {
                            db.collection("chats").document(chatId).update(
                                "members", FieldValue.arrayRemove(memberUid),
                                "memberNames.$memberUid", FieldValue.delete()
                            ).addOnFailureListener { error = "Не удалось удалить участника: ${it.localizedMessage}" }
                        }) { Text("Удалить", color = Color(0xFFE05260)) }
                    }
                }
                if (myUid in groupAdmins) {
                    TextButton(onClick = { groupAvatarPicker.launch("image/*") }) { Text("Изменить фото группы", color = Red) }
                    TextButton(onClick = { showMembersDialog = false; showAddMemberDialog = true }) {
                        Text("＋ Добавить участника", color = Red)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showMembersDialog = false }) { Text("Готово", color = Red) } },
        containerColor = Panel
    )

    if (showEditGroupDialog) AlertDialog(
        onDismissRequest = { showEditGroupDialog = false },
        title = { Text("Настройки группы", color = Ink) },
        text = { OutlinedTextField(value = editGroupTitle, onValueChange = { editGroupTitle = it.take(40) },
            label = { Text("Название группы") }, singleLine = true) },
        confirmButton = { TextButton(onClick = {
            val clean = editGroupTitle.trim()
            if (clean.isBlank()) error = "Название не может быть пустым"
            else db.collection("chats").document(chatId).update("title", clean)
                .addOnSuccessListener { currentChatTitle = clean; showEditGroupDialog = false }
                .addOnFailureListener { error = "Не удалось изменить группу: ${it.localizedMessage}" }
        }) { Text("Сохранить", color = Red) } },
        dismissButton = { TextButton(onClick = { showEditGroupDialog = false }) { Text("Отмена", color = Muted) } },
        containerColor = Panel
    )

    if (showAddMemberDialog) AlertDialog(
        onDismissRequest = { showAddMemberDialog = false },
        title = { Text("Добавить участника", color = Ink) },
        text = { OutlinedTextField(value = newMemberUsername, onValueChange = { newMemberUsername = it.removePrefix("@") },
            label = { Text("Username") }, prefix = { Text("@") }, singleLine = true) },
        confirmButton = { TextButton(onClick = {
            val clean = newMemberUsername.trim().lowercase()
            if (!Regex("^[a-z0-9_]{5,20}$").matches(clean)) { error = "Проверь username" }
            else db.collection("publicProfiles").whereEqualTo("usernameLower", clean).limit(1).get()
                .addOnSuccessListener { result ->
                    val profile = result.documents.firstOrNull()
                    if (profile == null) error = "Пользователь не найден"
                    else {
                        val uid = profile.id
                        val name = profile.getString("displayName") ?: profile.getString("username") ?: clean
                        db.collection("chats").document(chatId).update(
                            "members", FieldValue.arrayUnion(uid), "memberNames.$uid", name
                        ).addOnSuccessListener { newMemberUsername = ""; showAddMemberDialog = false }
                            .addOnFailureListener { error = "Не удалось добавить участника: ${it.localizedMessage}" }
                    }
                }.addOnFailureListener { error = "Ошибка поиска: ${it.localizedMessage}" }
        }) { Text("Добавить", color = Red) } },
        dismissButton = { TextButton(onClick = { showAddMemberDialog = false }) { Text("Отмена", color = Muted) } },
        containerColor = Panel
    )

    if (showBlockConfirm) AlertDialog(
        onDismissRequest = { showBlockConfirm = false },
        title = { Text("Заблокировать пользователя?", color = Ink) },
        text = { Text("Вы не сможете отправлять сообщения в этом чате, пока не снимете блокировку.", color = Muted) },
        confirmButton = {
            TextButton(onClick = {
                showBlockConfirm = false
                db.collection("chats").document(chatId).update("blockedBy", FieldValue.arrayUnion(myUid))
                    .addOnFailureListener { error = "Не удалось заблокировать: ${it.localizedMessage}" }
            }) { Text("Заблокировать", color = Color(0xFFE05260)) }
        },
        dismissButton = { TextButton(onClick = { showBlockConfirm = false }) { Text("Отмена", color = Muted) } },
        containerColor = Panel
    )

    viewingImageUrl?.let { imageUrl ->
        MediaImageViewer(
            imageUrl = imageUrl,
            onDismiss = { viewingImageUrl = null }
        )
    }

    viewingVideoUrl?.let { videoUrl ->
        MediaVideoViewer(
            videoUrl = videoUrl,
            onDismiss = { viewingVideoUrl = null }
        )
    }

    pendingVoiceFile?.let { voiceFile ->
        AlertDialog(
            onDismissRequest = {
                voiceFile.delete()
                pendingVoiceFile = null
                pendingVoiceDurationMs = 0L
            },
            title = { Text("Голосовое сообщение", color = Ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoiceMessagePlayer(Uri.fromFile(voiceFile).toString(), pendingVoiceDurationMs, true)
                    Text("Длительность: ${formatVoiceDuration(pendingVoiceDurationMs)}", color = Muted, fontSize = 12.sp)
                    Text("Прослушай запись перед отправкой.", color = Muted, fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val file = pendingVoiceFile
                    val duration = pendingVoiceDurationMs
                    pendingVoiceFile = null
                    pendingVoiceDurationMs = 0L
                    if (file != null) {
                        val uri = Uri.fromFile(file)
                        uploadChatMedia(
                            uri = uri,
                            mediaType = "audio",
                            temporaryUri = uri,
                            statusLabel = "Голосовое · ${formatVoiceDuration(duration)}",
                            audioDurationMs = duration
                        )
                    }
                }) { Text("Отправить", color = Red) }
            },
            dismissButton = {
                TextButton(onClick = {
                    voiceFile.delete()
                    pendingVoiceFile = null
                    pendingVoiceDurationMs = 0L
                }) { Text("Удалить", color = Muted) }
            },
            containerColor = Panel
        )
    }

    if (pendingMediaUri != null) {
        val previewUri = pendingMediaUri
        val previewType = pendingMediaType
        AlertDialog(
            onDismissRequest = {
                pendingMediaUri = null
                pendingMediaType = ""
                pendingMediaName = ""
                pendingMediaSize = null
            },
            title = { Text(if (previewType == "image") "Предпросмотр фото" else "Предпросмотр видео", color = Ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    if (previewType == "image") {
                        AsyncImage(
                            model = previewUri,
                            contentDescription = "Предпросмотр фотографии",
                            modifier = Modifier.fillMaxWidth().height(220.dp)
                                .clip(RoundedCornerShape(14.dp)).background(Bg),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Box(
                            Modifier.fillMaxWidth().height(160.dp)
                                .clip(RoundedCornerShape(14.dp)).background(Bg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("▶", color = Red, fontSize = 54.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(pendingMediaName, color = Ink, fontSize = 13.sp, maxLines = 2)
                    Text(formatMediaSize(pendingMediaSize), color = Muted, fontSize = 12.sp)
                    Text("Файл будет отправлен только после подтверждения.", color = Muted, fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = pendingMediaUri
                    val type = pendingMediaType
                    val originalSize = pendingMediaSize
                    pendingMediaUri = null
                    pendingMediaType = ""
                    pendingMediaName = ""
                    pendingMediaSize = null
                    if (uri != null && type.isNotBlank()) {
                        if (type == "image") {
                            uploadingMedia = true
                            uploadProgress = 0f
                            uploadStatus = "Подготовка фото…"
                            uploadCancelRequested = false
                            error = ""
                            val preparationJob = chatScope.launch(start = CoroutineStart.LAZY) {
                                var compressedUri: Uri? = null
                                try {
                                    val preparedUri = withContext(Dispatchers.IO) {
                                        compressChatImageForUpload(context, uri) {
                                            activePreparationJob?.isActive == false
                                        }
                                    }
                                    compressedUri = preparedUri
                                    val compressedSize = preparedUri.path?.let { File(it).length() }
                                    val useOriginal = originalSize != null &&
                                        compressedSize != null &&
                                        compressedSize >= originalSize
                                    val uploadUri = if (useOriginal) uri else preparedUri
                                    val temporaryUri = if (useOriginal) {
                                        preparedUri.path?.let { File(it).delete() }
                                        null
                                    } else {
                                        preparedUri
                                    }
                                    val statusLabel = if (
                                        originalSize != null &&
                                        compressedSize != null &&
                                        compressedSize < originalSize
                                    ) {
                                        "Фото: ${formatMediaSize(originalSize)} → ${formatMediaSize(compressedSize)}"
                                    } else {
                                        "Загрузка фото · ${formatMediaSize(if (useOriginal) originalSize else compressedSize)}"
                                    }
                                    uploadChatMedia(uploadUri, "image", temporaryUri, statusLabel)
                                } catch (exception: CancellationException) {
                                    compressedUri?.path?.let { File(it).delete() }
                                    uploadingMedia = false
                                    uploadProgress = 0f
                                    uploadStatus = ""
                                    uploadCancelRequested = false
                                    error = "Подготовка фото отменена"
                                } catch (exception: Exception) {
                                    compressedUri?.path?.let { File(it).delete() }
                                    uploadingMedia = false
                                    uploadProgress = 0f
                                    uploadStatus = ""
                                    error = "Не удалось подготовить фото: ${exception.localizedMessage ?: "неизвестная ошибка"}"
                                } finally {
                                    activePreparationJob = null
                                }
                            }
                            activePreparationJob = preparationJob
                            preparationJob.start()
                        } else {
                            uploadChatMedia(uri, type)
                        }
                    }
                }) { Text("Отправить", color = Red) }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingMediaUri = null
                    pendingMediaType = ""
                    pendingMediaName = ""
                    pendingMediaSize = null
                }) { Text("Отмена", color = Muted) }
            },
            containerColor = Panel
        )
    }

}

@Composable
private fun PublicProfileScreen(uid: String, db: FirebaseFirestore, onBack: () -> Unit) {
    var username by remember(uid) { mutableStateOf("") }
    var displayName by remember(uid) { mutableStateOf("") }
    var editDisplayName by remember(uid) { mutableStateOf("") }
    var bio by remember(uid) { mutableStateOf("") }
    var statusText by remember(uid) { mutableStateOf("") }
    var avatarUrl by remember(uid) { mutableStateOf("") }
    var loading by remember(uid) { mutableStateOf(true) }
    var error by remember(uid) { mutableStateOf("") }

    DisposableEffect(uid) {
        if (uid.isBlank()) {
            loading = false
            error = "Профиль не найден"
            onDispose { }
        } else {
            val registration = db.collection("publicProfiles").document(uid)
                .addSnapshotListener { doc, exception ->
                    if (exception != null) {
                        error = "Не удалось загрузить профиль: " + exception.localizedMessage
                    } else if (doc != null && doc.exists()) {
                        username = doc.getString("username") ?: doc.getString("nickname") ?: "Пользователь"
                        bio = doc.getString("bio") ?: ""
                        statusText = doc.getString("status") ?: ""
                        avatarUrl = doc.getString("avatarUrl") ?: ""
                    } else error = "Профиль не найден"
                    loading = false
                }
            onDispose { registration.remove() }
        }
    }

    Column(
        Modifier.fillMaxSize().background(Bg).statusBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(18.dp))
        Text("‹  Назад", color = Red, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onBack))
        Spacer(Modifier.height(30.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(112.dp).background(Color(0xFFDCEEFF), CircleShape), contentAlignment = Alignment.Center) {
                if (avatarUrl.isNotBlank()) AsyncImage(
                    model = avatarUrl, contentDescription = "Аватар пользователя",
                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop
                ) else Text(username.take(1).uppercase().ifBlank { "?" }, color = Red, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("@${username.ifBlank { "Пользователь" }}", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(12.dp))
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Red)
        if (error.isNotBlank()) Text(error, color = Color(0xFFE05260), fontSize = 13.sp)
        if (statusText.isNotBlank()) Text(statusText, color = Red, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
        Column(Modifier.fillMaxWidth().padding(top = 18.dp).background(Panel, RoundedCornerShape(18.dp)).padding(18.dp)) {
            Text("О себе", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(bio.ifBlank { "Пользователь пока не добавил описание." }, color = Ink, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun ProfileScreen(
    uid: String, email: String, db: FirebaseFirestore, storage: FirebaseStorage,
    onBack: () -> Unit, onSettings: () -> Unit, onUsernameChanged: (String) -> Unit, onLogout: () -> Unit
) {
    val context = LocalContext.current
    var username by remember(uid) { mutableStateOf("") }
    var displayName by remember(uid) { mutableStateOf("") }
    var editDisplayName by remember(uid) { mutableStateOf("") }
    var bio by remember(uid) { mutableStateOf("") }
    var statusText by remember(uid) { mutableStateOf("") }
    var editStatus by remember(uid) { mutableStateOf("") }
    var avatarUrl by remember(uid) { mutableStateOf("") }
    var editUsername by remember(uid) { mutableStateOf("") }
    var editBio by remember(uid) { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var showEdit by remember { mutableStateOf(false) }

    LaunchedEffect(uid) {
        if (uid.isNotBlank()) db.collection("users").document(uid).get().addOnSuccessListener { doc ->
            username = doc.getString("username") ?: doc.getString("nickname") ?: ""
            displayName = doc.getString("displayName") ?: username
            bio = doc.getString("bio") ?: ""
            statusText = doc.getString("status") ?: ""
            avatarUrl = doc.getString("avatarUrl") ?: ""
            editUsername = username
            editStatus = statusText
            editDisplayName = displayName
            editBio = bio
        }.addOnFailureListener { message = "Не удалось загрузить профиль: ${it.localizedMessage}" }
    }

    val picker = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            loading = true
            val previousAvatarUrl = avatarUrl
            val ref = storage.reference.child("avatars/$uid/profile_${System.currentTimeMillis()}.jpg")
            ref.putFile(uri, createUploadMetadata(context, uri, "image/jpeg")).continueWithTask { task ->
                if (!task.isSuccessful) throw task.exception ?: IllegalStateException("Ошибка загрузки")
                ref.downloadUrl
            }.addOnSuccessListener { download ->
                val url = download.toString()
                val data = mapOf("avatarUrl" to url)
                db.runBatch { batch ->
                    batch.set(db.collection("users").document(uid), data, com.google.firebase.firestore.SetOptions.merge())
                    batch.set(db.collection("publicProfiles").document(uid), data, com.google.firebase.firestore.SetOptions.merge())
                }.addOnSuccessListener {
                    avatarUrl = url
                    loading = false
                    message = "Аватар обновлён"

                    if (previousAvatarUrl.isNotBlank() && previousAvatarUrl != url) {
                        runCatching { storage.getReferenceFromUrl(previousAvatarUrl) }
                            .getOrNull()
                            ?.takeIf {
                                it.path.startsWith("avatars/$uid/") && it.path != ref.path
                            }
                            ?.delete()
                    }
                }.addOnFailureListener {
                    ref.delete()
                    loading = false
                    message = "Фото загружено, но профиль не обновлён: " + it.localizedMessage
                }
            }.addOnFailureListener { loading = false; message = "Не удалось загрузить аватар: ${it.localizedMessage}" }
        }
    }

    fun saveProfileChanges() {
        val nextUsername = editUsername.trim().removePrefix("@").lowercase()
        val nextBio = editBio.trim()
        val nextStatus = editStatus.trim()
        val nextDisplayName = editDisplayName.trim()
        if (nextDisplayName.isBlank() || nextDisplayName.length > 40) { message = "Имя: от 1 до 40 символов"; return }
        if (!Regex("^[a-z0-9_]{5,20}$").matches(nextUsername)) { message = "Username: 5–20 символов, латиница, цифры и _"; return }
        if (nextBio.length > 160) { message = "Описание не должно быть длиннее 160 символов"; return }
        if (nextStatus.length > 60) { message = "Статус не должен быть длиннее 60 символов"; return }
        loading = true
        val oldUsername = username
        val newRef = db.collection("usernames").document(nextUsername)
        db.runTransaction { transaction ->
            val existing = transaction.get(newRef)
            if (existing.exists() && existing.getString("uid") != uid) throw IllegalStateException("Этот username уже занят")
            val oldRef = if (oldUsername.isNotBlank() && oldUsername != nextUsername)
                db.collection("usernames").document(oldUsername) else null
            val oldDoc = if (oldRef != null) transaction.get(oldRef) else null
            transaction.set(newRef, mapOf("uid" to uid))
            if (oldRef != null && oldDoc?.exists() == true && oldDoc.getString("uid") == uid) transaction.delete(oldRef)
            val common = mapOf("uid" to uid, "username" to nextUsername, "usernameLower" to nextUsername,
                "nickname" to nextUsername, "displayName" to nextDisplayName, "bio" to nextBio, "status" to nextStatus, "avatarUrl" to avatarUrl)
            transaction.set(db.collection("users").document(uid), common, com.google.firebase.firestore.SetOptions.merge())
            transaction.set(db.collection("publicProfiles").document(uid), common, com.google.firebase.firestore.SetOptions.merge())
            null
        }.addOnSuccessListener {
            username = nextUsername; displayName = nextDisplayName; bio = nextBio; statusText = nextStatus; editUsername = nextUsername; editDisplayName = nextDisplayName; editBio = nextBio; editStatus = nextStatus
            onUsernameChanged(nextUsername); loading = false; showEdit = false; message = "Профиль сохранён"
        }.addOnFailureListener { loading = false; message = it.localizedMessage ?: "Не удалось сохранить профиль" }
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(22.dp))
        Text("‹  Назад", color = Red, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onBack))
        Spacer(Modifier.height(34.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(104.dp).background(Red.copy(alpha = 0.12f), CircleShape).clickable { picker.launch("image/*") }, contentAlignment = Alignment.Center) {
                if (avatarUrl.isNotBlank()) AsyncImage(model = avatarUrl, contentDescription = "Аватар", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Text("＋", color = Red, fontSize = 34.sp)
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text("Профиль", color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Нажми на фото, чтобы поставить аватар", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
            }
        }
        Spacer(Modifier.height(22.dp))
        Text(displayName.ifBlank { username }, color = Ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("@${username.ifBlank { "username" }}", color = Muted, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 3.dp))
        Text(email, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp))
        if (statusText.isNotBlank()) Text(statusText, color = Red, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
        Text(bio.ifBlank { "Добавь описание профиля" }, color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = { editUsername = username; editDisplayName = displayName; editBio = bio; editStatus = statusText; showEdit = true }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) { Text("Изменить профиль", color = Red) }
        OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) { Text("⚙  Настройки", color = Red) }
        if (message.isNotBlank()) Text(message, color = Red, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = Red)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("Выйти из аккаунта", color = Color.White) }
        Spacer(Modifier.height(30.dp))
    }
    if (showEdit) AlertDialog(
        onDismissRequest = { if (!loading) showEdit = false },
        title = { Text("Редактировать профиль", color = Ink) },
        text = {
            Column {
                OutlinedTextField(value = editDisplayName, onValueChange = { editDisplayName = it.take(40) }, label = { Text("Имя") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = editUsername, onValueChange = { editUsername = it }, label = { Text("Username") }, prefix = { Text("@") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = editStatus, onValueChange = { editStatus = it.take(60) }, label = { Text("Статус") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = editBio, onValueChange = { editBio = it.take(160) }, label = { Text("Описание") }, minLines = 3, maxLines = 4)
                Text("${editBio.length}/160", color = Muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.End))
            }
        },
        confirmButton = { TextButton(onClick = { saveProfileChanges() }, enabled = !loading) { Text("Сохранить", color = Red) } },
        dismissButton = { TextButton(onClick = { showEdit = false }, enabled = !loading) { Text("Отмена", color = Muted) } },
        containerColor = Panel
    )
}

@Composable
private fun SettingToggleRow(title: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsScreen(section: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("neurogram_settings", android.content.Context.MODE_PRIVATE) }
    val defaults = mapOf("privacy_online" to true, "privacy_read_receipts" to true, "privacy_photo" to true, "privacy_phone" to false,
        "notify_enabled" to true, "notify_preview" to true, "notify_sound" to true, "notify_vibration" to true,
        "chat_enter_send" to false, "chat_media_auto" to false)
    val options = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>().apply { defaults.forEach { (k, v) -> put(k, prefs.getBoolean(k, v)) } } }
    var privacySyncMessage by remember { mutableStateOf("") }
    DisposableEffect(section) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (section != "privacy" || uid.isNullOrBlank()) {
            onDispose { }
        } else {
            val listener = FirebaseFirestore.getInstance().collection("users").document(uid)
                .addSnapshotListener { doc, exception ->
                    if (exception == null && doc != null && doc.exists()) {
                        doc.getBoolean("showOnlineStatus")?.let { remoteValue ->
                            options["privacy_online"] = remoteValue
                            prefs.edit().putBoolean("privacy_online", remoteValue).apply()
                        }
                    }
                }
            onDispose { listener.remove() }
        }
    }
    fun setOption(key: String, value: Boolean) {
        val previousValue = options[key] == true
        options[key] = value
        prefs.edit().putBoolean(key, value).apply()
        if (key == "privacy_online") {
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            if (uid == null) {
                privacySyncMessage = "Войдите в аккаунт, чтобы синхронизировать настройку."
            } else {
                val privacyData = mapOf(
                    "showOnlineStatus" to value,
                    "online" to FieldValue.delete(),
                    "lastSeen" to FieldValue.delete()
                )
                val db = FirebaseFirestore.getInstance()
                db.runBatch { batch ->
                    batch.set(db.collection("publicProfiles").document(uid), privacyData, com.google.firebase.firestore.SetOptions.merge())
                    batch.set(db.collection("users").document(uid), privacyData, com.google.firebase.firestore.SetOptions.merge())
                }.addOnSuccessListener {
                    privacySyncMessage = if (value) "Статус активности снова виден." else "Статус активности скрыт."
                }.addOnFailureListener {
                    options[key] = previousValue
                    prefs.edit().putBoolean(key, previousValue).apply()
                    privacySyncMessage = "Не удалось сохранить настройку. Прежнее значение восстановлено: ${it.localizedMessage}"
                }
            }
        }
    }
    fun saveTheme(value: Boolean) { appDarkTheme = value; prefs.edit().putBoolean("dark_theme", value).apply() }
    fun saveScale(value: Float) { appMessageScale = value; prefs.edit().putFloat("message_scale", value).apply() }
    val title = when(section) {
        "privacy" -> "Приватность и безопасность"
        "notifications" -> "Уведомления"
        "chat_settings" -> "Чаты и данные"
        "appearance" -> "Оформление"
        else -> "О приложении"
    }
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = Red, fontSize = 28.sp, modifier = Modifier.clickable(onClick = onBack).padding(end = 12.dp))
            Text("Настройки", color = Muted, fontSize = 14.sp)
        }
        Spacer(Modifier.height(22.dp))
        Text(title, color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        when(section) {
            "privacy" -> Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(17.dp)) {
                SettingToggleRow("Показывать статус в сети", "Видимость статуса активности", options["privacy_online"] == true) { setOption("privacy_online", it) }
                SettingToggleRow("Отчёты о прочтении", "Разрешить отметки о прочтении сообщений", options["privacy_read_receipts"] == true) { setOption("privacy_read_receipts", it) }
                SettingToggleRow("Фото профиля всем", "Разрешить другим пользователям видеть фото", options["privacy_photo"] == true) { setOption("privacy_photo", it) }
                SettingToggleRow("Разрешить поиск по телефону", "Поиск аккаунта по номеру телефона", options["privacy_phone"] == true) { setOption("privacy_phone", it) }
                Text(privacySyncMessage.ifBlank { "Скрытие статуса также скрывает время последнего посещения. Остальные параметры пока сохраняются на этом устройстве." }, color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            }
            "notifications" -> Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(17.dp)) {
                SettingToggleRow("Уведомления", "Общий переключатель уведомлений", options["notify_enabled"] == true) { setOption("notify_enabled", it) }
                SettingToggleRow("Предпросмотр сообщений", "Показывать текст в уведомлениях", options["notify_preview"] == true) { setOption("notify_preview", it) }
                SettingToggleRow("Звук", "Звуковой сигнал новых сообщений", options["notify_sound"] == true) { setOption("notify_sound", it) }
                SettingToggleRow("Вибрация", "Вибрация при новых сообщениях", options["notify_vibration"] == true) { setOption("notify_vibration", it) }
                Text("Фоновые push-уведомления требуют серверной функции Firebase; на текущем Spark она не развёрнута.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            }
            "chat_settings" -> Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(17.dp)) {
                SettingToggleRow("Отправка клавишей Enter", "Отправлять сообщение нажатием Enter", options["chat_enter_send"] == true) { setOption("chat_enter_send", it) }
                SettingToggleRow("Автозагрузка медиа", "Автоматически загружать фото и видео", options["chat_media_auto"] == true) { setOption("chat_media_auto", it) }
                Text("Размер текста сообщений", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Slider(value = appMessageScale, onValueChange = { saveScale(it) }, valueRange = 0.85f..1.3f, steps = 8)
                Text(when { appMessageScale < 0.98f -> "Маленький"; appMessageScale > 1.12f -> "Крупный"; else -> "Стандартный" }, color = Red, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            "appearance" -> Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(17.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (appDarkTheme) "Тёмная тема" else "Светлая тема", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("Переключение светлого и тёмного режима", color = Muted, fontSize = 12.sp)
                    }
                    Switch(checked = appDarkTheme, onCheckedChange = { saveTheme(it) })
                }
            }
            else -> Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(17.dp)) {
                Text("NeuroGram", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Версия ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                Text("Общайся, находи людей и настраивай NeuroGram под себя.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
}