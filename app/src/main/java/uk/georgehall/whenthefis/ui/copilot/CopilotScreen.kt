package uk.georgehall.whenthefis.ui.copilot

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.ui.LocalSnackbar
import uk.georgehall.whenthefis.ui.components.rememberHaptics
import uk.georgehall.whenthefis.ui.theme.Aurora
import java.io.File

private val QUICK = listOf(
    "What's left today?" to false,
    "Plan the week" to false,
    "Add school letter" to true,
    "What's overdue?" to false,
    "Who's doing what tomorrow?" to false,
)

@Composable
fun CopilotScreen(vm: CopilotViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val snackbar = LocalSnackbar.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    var attachMenu by remember { mutableStateOf(false) }
    var pendingCamera by remember { mutableStateOf<Uri?>(null) }
    val listState = rememberLazyListState()
    val voice = remember { VoiceInput(ctx) }
    DisposableEffect(Unit) { onDispose { voice.destroy() } }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(ui.messages.size, ui.thinking) { if (ui.messages.isNotEmpty()) listState.animateScrollToItem(ui.messages.size + 1) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        pendingCamera?.let { if (ok) vm.attach(listOf(it), true) }
        pendingCamera = null
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris -> if (uris.isNotEmpty()) vm.attach(uris, true) }
    val docs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.attach(uris, false) }
    fun openCamera() {
        val dir = File(ctx.cacheDir, "captures").apply { mkdirs() }
        val f = File(dir, "scan-${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        pendingCamera = uri
        runCatching { camera.launch(uri) }.onFailure { scope.launch { snackbar.showSnackbar("No camera app available") } }
    }

    fun startVoice() {
        haptics.tick()
        vm.stopSpeaking()
        voice.start(
            onResult = { text -> haptics.tick(); vm.send(text, viaVoice = true) },
            onFailure = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
        )
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoice() else scope.launch { snackbar.showSnackbar("Allow the microphone to talk to Copilot") }
    }
    fun withMic(block: () -> Unit) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) block()
        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        GlowHeader(ui.speakReplies, onSpeak = { vm.setSpeak(!ui.speakReplies) }, onReset = { vm.clear(); input = "" }, showReset = ui.messages.isNotEmpty())
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ui.messages.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Ask me anything about the household.", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text("I can add, move and tick things off. Snap a bill, letter or email and I'll pull out the dates.", style = MaterialTheme.typography.bodyMedium, color = Aurora.Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            items(ui.messages, key = { it.id }) { m -> Bubble(m) }
            if (ui.thinking) item(key = "thinking") { Thinking() }
            item(key = "end") { Spacer(Modifier.height(4.dp)) }
        }

        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
            items(QUICK) { (q, camera) ->
                Surface(
                    onClick = {
                        if (camera) { input = "Here's a school letter. Add anything we need to do or remember, with dates."; openCamera() }
                        else vm.send(q)
                    },
                    shape = CircleShape, color = Aurora.Card, border = androidx.compose.foundation.BorderStroke(1.dp, Aurora.Border),
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (camera) { Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(16.dp), tint = Aurora.Violet); Spacer(Modifier.size(6.dp)) }
                        Text(q, style = MaterialTheme.typography.labelLarge, color = Aurora.Ink)
                    }
                }
            }
        }

        AnimatedVisibility(ui.pendingAttachments.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                items(ui.pendingAttachments, key = { it.uri.toString() }) { a ->
                    Box {
                        AttachmentThumb(a, 64)
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(2.dp).size(20.dp).clip(CircleShape).background(Color.Black.copy(alpha = .55f))
                                .pointerInput(a) { detectTapGestures { vm.removeAttachment(a) } },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Close, "Remove", tint = Color.White, modifier = Modifier.size(14.dp)) }
                    }
                }
            }
        }

        Surface(color = Aurora.Card, shadowElevation = 0.dp, border = androidx.compose.foundation.BorderStroke(1.dp, Aurora.Border), shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
                Box {
                    IconButton({ attachMenu = true }) { Icon(Icons.Rounded.AttachFile, "Attach", tint = Aurora.Muted) }
                    DropdownMenu(attachMenu, { attachMenu = false }) {
                        DropdownMenuItem({ Text("Photo library") }, { attachMenu = false; gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null) })
                        DropdownMenuItem({ Text("PDF or document") }, { attachMenu = false; docs.launch(arrayOf("application/pdf", "image/*", "text/plain")) }, leadingIcon = { Icon(Icons.Rounded.Description, null) })
                    }
                }
                IconButton(::openCamera) { Icon(Icons.Rounded.PhotoCamera, "Take a photo", tint = Aurora.Violet) }
                TextField(
                    value = if (voice.listening) voice.partial.ifEmpty { "Listening…" } else input,
                    onValueChange = { if (!voice.listening) input = it },
                    placeholder = { Text("Ask Copilot…") },
                    modifier = Modifier.weight(1f),
                    maxLines = 5,
                    shape = RoundedCornerShape(20.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Aurora.Canvas, unfocusedContainerColor = Aurora.Canvas,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                Spacer(Modifier.size(6.dp))
                if (input.isNotBlank() || ui.pendingAttachments.isNotEmpty()) {
                    RoundAction(Icons.AutoMirrored.Rounded.Send, "Send", Aurora.Violet, enabled = !ui.thinking, onTap = { vm.send(input); input = "" })
                } else {
                    MicButton(
                        listening = voice.listening, level = voice.level,
                        onTap = { withMic { if (voice.listening) voice.stop() else startVoice() } },
                        onHoldStart = { withMic { if (!voice.listening) startVoice() } },
                        onHoldEnd = { if (voice.listening) voice.stop() },
                    )
                }
            }
        }
    }
}

@Composable
private fun GlowHeader(speaking: Boolean, onSpeak: () -> Unit, onReset: () -> Unit, showReset: Boolean) {
    val t = rememberInfiniteTransition(label = "glow")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4000), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(1f, 0f, infiniteRepeatable(tween(5200), RepeatMode.Reverse), label = "b")
    Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)).background(Aurora.Canvas)) {
        Box(Modifier.fillMaxSize().blur(40.dp).background(
            Brush.radialGradient(listOf(Aurora.Pink.copy(alpha = .75f), Color.Transparent), center = Offset(200f + a * 500f, 120f), radius = 420f),
        ))
        Box(Modifier.fillMaxSize().blur(40.dp).background(
            Brush.radialGradient(listOf(Aurora.Sky.copy(alpha = .7f), Color.Transparent), center = Offset(900f - b * 500f, 260f), radius = 460f),
        ))
        Box(Modifier.fillMaxSize().blur(50.dp).background(
            Brush.radialGradient(listOf(Aurora.VioletLight.copy(alpha = .6f), Color.Transparent), center = Offset(500f, 60f + a * 140f), radius = 380f),
        ))
        Row(Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Aurora.Pink, Aurora.Violet, Aurora.Sky))), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White)
            }
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Copilot", style = MaterialTheme.typography.headlineSmall, color = Aurora.Ink)
                Text("Your household sidekick", style = MaterialTheme.typography.bodySmall, color = Aurora.Body)
            }
            IconButton(onSpeak) { Icon(if (speaking) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff, if (speaking) "Stop reading replies aloud" else "Read replies aloud", tint = Aurora.Ink) }
            if (showReset) IconButton(onReset) { Icon(Icons.Rounded.RestartAlt, "New chat", tint = Aurora.Ink) }
        }
    }
}

@Composable
private fun Bubble(m: ChatMessage) {
    val mine = m.role == "user"
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (m.attachments.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                m.attachments.forEach { AttachmentThumb(it, 72) }
            }
            Surface(
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = if (mine) 20.dp else 6.dp, bottomEnd = if (mine) 6.dp else 20.dp),
                color = when { mine -> Aurora.Violet; m.error -> Color(0xFFFDECEA); else -> Aurora.Card },
                border = if (mine) null else androidx.compose.foundation.BorderStroke(1.dp, Aurora.Border),
                modifier = Modifier.widthIn(max = 320.dp),
            ) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (mine) Text(m.text, color = Color.White, style = MaterialTheme.typography.bodyLarge)
                    else MarkdownText(m.text, colour = if (m.error) Color(0xFFC2362B) else Aurora.Ink)
                }
            }
        }
    }
}

@Composable
private fun AttachmentThumb(a: ChatAttachment, size: Int) {
    if (a.isImage) AsyncImage(model = a.uri, contentDescription = a.name, contentScale = ContentScale.Crop, modifier = Modifier.size(size.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, Aurora.Border, RoundedCornerShape(14.dp)))
    else Box(Modifier.size(size.dp).clip(RoundedCornerShape(14.dp)).background(Aurora.VioletWash), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Description, null, tint = Aurora.Violet)
            Text(a.name.takeLast(10), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
private fun Thinking() {
    val t = rememberInfiniteTransition(label = "dots")
    Row(Modifier.clip(RoundedCornerShape(20.dp)).background(Aurora.Card).border(1.dp, Aurora.Border, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { i ->
            val s by t.animateFloat(0.5f, 1f, infiniteRepeatable(tween(500, delayMillis = i * 160), RepeatMode.Reverse), label = "d$i")
            Box(Modifier.size(8.dp).graphicsLayer { scaleX = s; scaleY = s; alpha = s }.clip(CircleShape).background(Aurora.VioletLight))
        }
    }
}

@Composable
private fun RoundAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, colour: Color, enabled: Boolean = true, onTap: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(if (enabled) colour else Aurora.Border).pointerInput(enabled) { detectTapGestures { if (enabled) onTap() } },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White) }
}

/** Tap to toggle listening; press and hold to talk, release to send. */
@Composable
private fun MicButton(listening: Boolean, level: Float, onTap: () -> Unit, onHoldStart: () -> Unit, onHoldEnd: () -> Unit) {
    val pulse by animateFloatAsState(if (listening) 1f + level * 0.35f else 1f, label = "pulse")
    Box(contentAlignment = Alignment.Center) {
        if (listening) Box(Modifier.size(48.dp).graphicsLayer { scaleX = pulse + .15f; scaleY = pulse + .15f }.clip(CircleShape).background(Aurora.Pink.copy(alpha = .3f)))
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Aurora.Pink, Aurora.Violet)))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onLongPress = { onHoldStart() },
                        onPress = {
                            val start = System.currentTimeMillis()
                            tryAwaitRelease()
                            if (System.currentTimeMillis() - start > 500) onHoldEnd()
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) { Icon(if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic, if (listening) "Stop listening" else "Speak (tap, or hold to talk)", tint = Color.White) }
    }
}
