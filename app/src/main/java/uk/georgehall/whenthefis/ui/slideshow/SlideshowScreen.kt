package uk.georgehall.whenthefis.ui.slideshow

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.georgehall.whenthefis.core.Crop
import uk.georgehall.whenthefis.core.Photos
import uk.georgehall.whenthefis.core.UprightJpeg
import uk.georgehall.whenthefis.data.remote.SlideshowPhotoDto
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.GoodStuffRepository
import uk.georgehall.whenthefis.ui.LocalSnackbar
import uk.georgehall.whenthefis.ui.components.EmptyState
import uk.georgehall.whenthefis.ui.components.GhostPillButton
import uk.georgehall.whenthefis.ui.components.PillButton
import uk.georgehall.whenthefis.ui.theme.Aurora
import javax.inject.Inject

/** What the crop screen is working on: a new picture (bytes ready to send) or an existing slide to re-crop. */
sealed interface Cropping {
    data class New(val jpeg: UprightJpeg, val preview: android.graphics.Bitmap) : Cropping
    data class Existing(val photo: SlideshowPhotoDto) : Cropping
}

@HiltViewModel
class SlideshowViewModel @Inject constructor(private val repo: GoodStuffRepository, @ApplicationContext private val ctx: Context) : ViewModel() {
    val photos = MutableStateFlow<List<SlideshowPhotoDto>>(emptyList())
    val loading = MutableStateFlow(true)
    val busy = MutableStateFlow(false)
    val cropping = MutableStateFlow<Cropping?>(null)
    val message = MutableStateFlow<String?>(null)

    init { load() }

    fun load() = viewModelScope.launch {
        repo.slideshow().onSuccess { photos.value = it }.onFailure { message.value = it.userMessage }
        loading.value = false
    }

    fun picked(uri: Uri) = viewModelScope.launch {
        busy.value = true
        runCatching {
            val jpeg = Photos.prepare(ctx, uri, maxMegapixels = 12.5, maxBytes = 15_000_000)
            val preview = withContext(Dispatchers.Default) {
                val o = BitmapFactory.Options().apply { inSampleSize = maxOf(1, jpeg.width / 1600) }
                BitmapFactory.decodeByteArray(jpeg.bytes, 0, jpeg.bytes.size, o)
            }
            cropping.value = Cropping.New(jpeg, preview)
        }.onFailure { message.value = it.message ?: "That picture couldn't be opened." }
        busy.value = false
    }

    fun recrop(p: SlideshowPhotoDto) { cropping.value = Cropping.Existing(p) }
    fun cancelCrop() { cropping.value = null }

    fun save(crop: Crop) = viewModelScope.launch {
        val c = cropping.value ?: return@launch
        busy.value = true
        val r = when (c) {
            is Cropping.New -> repo.uploadSlide(c.jpeg.bytes, crop)
            is Cropping.Existing -> repo.recrop(c.photo.id, crop)
        }
        r.onSuccess { cropping.value = null; message.value = if (c is Cropping.New) "Added to the slideshow" else "Re-cropped"; load() }
            .onFailure { message.value = it.userMessage }
        busy.value = false
    }

    fun delete(p: SlideshowPhotoDto) = viewModelScope.launch {
        repo.deleteSlide(p.id).onSuccess { message.value = "Photo deleted"; load() }.onFailure { message.value = it.userMessage }
    }
}

/** The household's slideshow library for the kitchen screensaver. Every photo becomes a 16:9 slide. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlideshowScreen(onBack: () -> Unit, vm: SlideshowViewModel = hiltViewModel()) {
    val photos by vm.photos.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val cropping by vm.cropping.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    LaunchedEffect(msg) { msg?.let { snackbar.showSnackbar(it); vm.message.value = null } }
    var confirmDelete by remember { mutableStateOf<SlideshowPhotoDto?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(vm::picked) }
    val pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    cropping?.let { c -> CropScreen(c, busy, onCancel = vm::cancelCrop, onSave = vm::save); return }

    Scaffold(
        containerColor = Aurora.Canvas,
        topBar = {
            TopAppBar(
                title = { Text("Slideshow photos", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    IconButton({ vm.load() }, enabled = !busy) { Icon(androidx.compose.material.icons.Icons.Rounded.Refresh, "Refresh photos", tint = Aurora.Violet) }
                    IconButton(pick, enabled = !busy) { Icon(Icons.Rounded.AddPhotoAlternate, "Add a photo", tint = Aurora.Violet) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Aurora.Canvas),
            )
        },
    ) { pad ->
        LazyVerticalGrid(GridCells.Adaptive(160.dp), Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text("The kitchen display shows these when it's resting. Each one is cropped to fit a widescreen frame.", style = MaterialTheme.typography.bodyMedium, color = Aurora.Muted)
                    Spacer(Modifier.height(10.dp))
                    PillButton("Add a photo", pick, loading = busy, icon = Icons.Rounded.AddPhotoAlternate)
                }
            }
            if (!loading && photos.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState("🖼️", "No photos yet", "Add a few favourites and the kitchen screen will show them as a slideshow.")
            }
            if (loading) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(color = Aurora.Violet) } }
            items(photos, key = { it.id }) { p ->
                Column {
                    AsyncImage(p.thumbUrl, null, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Aurora.VioletWash), contentScale = ContentScale.Crop)
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        if (p.originalUrl != null && p.originalWidth != null && p.originalHeight != null) IconButton({ vm.recrop(p) }) { Icon(Icons.Rounded.Crop, "Re-crop", tint = Aurora.Violet) }
                        IconButton({ confirmDelete = p }) { Icon(Icons.Rounded.Delete, "Delete", tint = Aurora.Muted) }
                    }
                }
            }
        }
    }
    confirmDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this photo?") },
            text = { Text("It comes out of the slideshow for everyone.") },
            confirmButton = { TextButton({ confirmDelete = null; vm.delete(p) }) { Text("Delete") } },
            dismissButton = { TextButton({ confirmDelete = null }) { Text("Keep") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CropScreen(c: Cropping, busy: Boolean, onCancel: () -> Unit, onSave: (Crop) -> Unit) {
    BackHandler(onBack = onCancel)
    val (w, h, initial) = when (c) {
        is Cropping.New -> Triple(c.jpeg.width, c.jpeg.height, null)
        is Cropping.Existing -> Triple(c.photo.originalWidth!!, c.photo.originalHeight!!, c.photo.crop?.let { Crop(it.x, it.y, it.width) })
    }
    var crop by remember(c) { mutableStateOf(initial ?: Crop.of(w, h)) }
    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                title = { Text("Frame your slide", color = Color.White) },
                navigationIcon = { IconButton(onCancel) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Cancel", tint = Color.White) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black),
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Drag to move the frame. Pinch to make it bigger or smaller.", color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.bodyMedium)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CropEditor(w, h, initial, onChange = { crop = it }) {
                    when (c) {
                        is Cropping.New -> Image(c.preview.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                        is Cropping.Existing -> AsyncImage(c.photo.originalUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostPillButton("Cancel", onCancel, colour = Color.White)
                PillButton(if (c is Cropping.New) "Add to slideshow" else "Save crop", { onSave(crop) }, Modifier.weight(1f), loading = busy, enabled = !busy)
            }
        }
    }
}
