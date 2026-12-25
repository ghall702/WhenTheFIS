package uk.georgehall.whenthefis.ui.slideshow

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import uk.georgehall.whenthefis.core.Crop

/**
 * Shows a picture with a 16:9 frame over it. Drag to move the frame, pinch to change its size. [image] draws the
 * picture filling the box; [w]×[h] are the picture's upright pixels, which is what the crop is measured in.
 */
@Composable
fun CropEditor(w: Int, h: Int, initial: Crop?, onChange: (Crop) -> Unit, modifier: Modifier = Modifier, image: @Composable () -> Unit) {
    val full = remember(w, h) { Crop.of(w, h) }
    var zoom by remember(w, h) { mutableFloatStateOf(initial?.let { full.width.toFloat() / it.width } ?: 1f) }
    var cx by remember(w, h) { mutableFloatStateOf(initial?.let { (it.x + it.width / 2f) / w } ?: 0.5f) }
    var cy by remember(w, h) { mutableFloatStateOf(initial?.let { (it.y + it.height / 2f) / h } ?: 0.5f) }
    val crop = Crop.of(w, h, zoom, cx, cy)
    remember(crop) { onChange(crop); 0 }

    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(w.toFloat() / h)) {
        image()
        Canvas(
            Modifier.fillMaxSize().pointerInput(w, h) {
                detectTransformGestures { _, pan, z, _ ->
                    val maxZoom = (full.width.toFloat() / Crop.MIN_WIDTH).coerceAtLeast(1f)
                    zoom = (zoom * z).coerceIn(1f, maxZoom)
                    cx += pan.x / size.width
                    cy += pan.y / size.height
                    // Keep the centre where the frame really is, so it never drifts off the edge.
                    val c = Crop.of(w, h, zoom, cx, cy)
                    cx = (c.x + c.width / 2f) / w
                    cy = (c.y + c.height / 2f) / h
                }
            },
        ) {
            val k = size.width / w
            val tl = Offset(crop.x * k, crop.y * k)
            val sz = Size(crop.width * k, crop.height * k)
            val dim = Color.Black.copy(alpha = 0.55f)
            drawRect(dim, Offset.Zero, Size(size.width, tl.y))
            drawRect(dim, Offset(0f, tl.y + sz.height), Size(size.width, size.height - tl.y - sz.height))
            drawRect(dim, Offset(0f, tl.y), Size(tl.x, sz.height))
            drawRect(dim, Offset(tl.x + sz.width, tl.y), Size(size.width - tl.x - sz.width, sz.height))
            drawRect(Color.White, tl, sz, style = Stroke(width = 2.5f * density))
            // Rule-of-thirds guides.
            for (i in 1..2) {
                drawLine(Color.White.copy(alpha = .4f), Offset(tl.x + sz.width * i / 3, tl.y), Offset(tl.x + sz.width * i / 3, tl.y + sz.height), 1f * density)
                drawLine(Color.White.copy(alpha = .4f), Offset(tl.x, tl.y + sz.height * i / 3), Offset(tl.x + sz.width, tl.y + sz.height * i / 3), 1f * density)
            }
        }
    }
}
