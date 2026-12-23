package io.github.jobersi10.cameracompanion.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.Inspection
import io.github.jobersi10.cameracompanion.InspectionOptions
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Small pictures for the filmstrip, kept while the app runs. */
private val stripPictures = LruCache<Uri, Bitmap>(200)

private suspend fun stripPicture(context: Context, item: ViewerItem): Bitmap? = stripPictures.get(item.uri) ?: run {
    val picture = if (!item.isVideo) PhotoDecoder.decode(context, item.uri, 200) else withContext(Dispatchers.IO) {
        try {
            context.contentResolver.loadThumbnail(item.uri, Size(200, 200), null)
        } catch (_: IOException) {
            null
        }
    }
    picture?.also { stripPictures.put(item.uri, it) }
}

/** All photos in a row at the bottom. The chosen one stays in the middle. */
@Composable
fun Filmstrip(items: List<ViewerItem>, chosen: Int, other: Int? = null, onChoose: (Int) -> Unit) {
    val context = LocalContext.current
    val list = rememberLazyListState((chosen - 2).coerceAtLeast(0))
    LaunchedEffect(chosen) { list.animateScrollToItem((chosen - 2).coerceAtLeast(0)) }
    LazyRow(
        Modifier.fillMaxWidth().height(60.dp), list, contentPadding = PaddingValues(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(items, key = { _, item -> item.uri.toString() }) { index, item ->
            val picture by produceState(stripPictures.get(item.uri), item.uri) { value = stripPicture(context, item) }
            val description = stringResource(R.string.filmstrip_photo, index + 1)
            val color = when (index) {
                chosen -> Color.White
                other -> MaterialTheme.colorScheme.primary
                else -> Color.Transparent
            }
            Box(
                Modifier.size(if (index == chosen) 54.dp else 46.dp).clip(MaterialTheme.shapes.extraSmall)
                    .background(Color.DarkGray).border(2.dp, color, MaterialTheme.shapes.extraSmall)
                    .clickable { onChoose(index) }.semantics {
                        contentDescription = description
                        selected = index == chosen
                    },
            ) { picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        }
    }
}

/** The inspection tools that can be switched on, and what they measured. */
@Composable
fun InspectionPanel(options: InspectionOptions, result: Inspection?, onChange: (InspectionOptions) -> Unit) = Column(
    Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp),
) {
    if (options.histogram && result?.histogram != null) {
        Box(Modifier.fillMaxWidth().height(72.dp)) {
            Histogram(result.histogram, result.colorHistogram, Modifier.fillMaxSize().clip(MaterialTheme.shapes.small).background(Color(0xe0101010)))
        }
    }
    if (options.clipping && result != null) {
        fun percent(share: Float) = String.format(Locale.getDefault(), "%.1f", share * 100)
        Text(
            stringResource(R.string.inspect_lost, percent(result.blownShare), percent(result.crushedShare)),
            color = Color.White, style = MaterialTheme.typography.labelMedium,
        )
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        FilterChip(options.histogram, { onChange(options.copy(histogram = !options.histogram)) }, { Text(stringResource(R.string.monitor_histogram)) })
        FilterChip(options.clipping, { onChange(options.copy(clipping = !options.clipping)) }, { Text(stringResource(R.string.inspect_clipping)) })
        FilterChip(options.peaking, { onChange(options.copy(peaking = !options.peaking)) }, { Text(stringResource(R.string.monitor_peaking)) })
        FilterChip(options.sampling, { onChange(options.copy(sampling = !options.sampling)) }, { Text(stringResource(R.string.inspect_sample)) })
    }
}

/** The colour under the finger, with an enlarged view of the pixels around it. [place] runs from 0 to 1. */
@Composable
fun Loupe(photo: Bitmap, place: Offset, onScreen: Offset) {
    val x = (place.x * photo.width).toInt().coerceIn(0, photo.width - 1)
    val y = (place.y * photo.height).toInt().coerceIn(0, photo.height - 1)
    val color = photo.getPixel(x, y)
    Canvas(Modifier.fillMaxSize()) {
        drawCircle(Color.Black, 9.dp.toPx(), onScreen, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
        drawCircle(Color.White, 9.dp.toPx(), onScreen, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
    }
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = 96.dp).clip(MaterialTheme.shapes.medium).background(Color(0xe0101010)).padding(8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Canvas(Modifier.size(96.dp).clip(CircleShape)) {
                // 25 pixels across, each as a small square.
                val side = size.width / LOUPE_PIXELS
                for (row in 0 until LOUPE_PIXELS) for (column in 0 until LOUPE_PIXELS) {
                    val pixelX = x + column - LOUPE_PIXELS / 2
                    val pixelY = y + row - LOUPE_PIXELS / 2
                    if (pixelX !in 0 until photo.width || pixelY !in 0 until photo.height) continue
                    drawRect(Color(photo.getPixel(pixelX, pixelY)), Offset(column * side, row * side), androidx.compose.ui.geometry.Size(side + 0.5f, side + 0.5f))
                }
                val middle = LOUPE_PIXELS / 2 * side
                drawRect(
                    Color.White, Offset(middle, middle), androidx.compose.ui.geometry.Size(side, side),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()),
                )
            }
            Column {
                val red = color shr 16 and 0xff
                val green = color shr 8 and 0xff
                val blue = color and 0xff
                Text("R $red  G $green  B $blue", color = Color.White, style = MaterialTheme.typography.titleSmall)
                Text(String.format(Locale.US, "#%06X", color and 0xffffff), color = Color.White, style = MaterialTheme.typography.bodyMedium)
                val light = (red * 0.2126f + green * 0.7152f + blue * 0.0722f) / 2.55f
                Text(stringResource(R.string.inspect_brightness, light.roundToInt()), color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Text("$x, $y", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
            }
            Box(Modifier.size(36.dp).clip(CircleShape).background(Color(color)).border(1.dp, Color.White, CircleShape))
        }
    }
}

private const val LOUPE_PIXELS = 25

/** Turned and mirrored for looking at it only. */
fun Bitmap.viewed(turns: Int, isMirrored: Boolean): Bitmap {
    if (turns % 4 == 0 && !isMirrored) return this
    val matrix = Matrix().apply {
        if (isMirrored) postScale(-1f, 1f)
        postRotate(turns % 4 * 90f)
    }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, false)
}
