package com.trendoc.pdflite.ui.scan

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.trendoc.pdflite.R

private fun fittedArea(area: Size, image: Bitmap, margin: Float): Pair<Offset, Size> {
    val width = (area.width - margin * 2).coerceAtLeast(1f)
    val height = (area.height - margin * 2).coerceAtLeast(1f)
    val scale = minOf(width / image.width, height / image.height)
    val size = Size(image.width * scale, image.height * scale)
    return Offset((area.width - size.width) / 2, (area.height - size.height) / 2) to size
}

@Composable
fun CropEditor(
    image: Bitmap,
    isBusy: Boolean,
    onRotate: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: (List<CropPoint>, Float) -> Unit,
    initialCorners: List<CropPoint> = defaultCropCorners,
    initialBrightness: Float? = null,
    detectedCorners: List<CropPoint>? = null,
    enhancement: Enhancement? = null,
    onEnhancement: (Enhancement) -> Unit = {}
) {
    var corners by remember(image) { mutableStateOf(initialCorners) }
    val source = remember(image) { CropPreview(image) }
    var brightness by remember(image) { mutableFloatStateOf(initialBrightness ?: source.suggestedLevel) }
    val preview = remember(source, brightness, enhancement) {
        source.render(brightness, enhancement ?: Enhancement()).asImageBitmap()
    }
    val accent = MaterialTheme.colorScheme.primary
    val valid = isConvexQuad(corners)

    BackHandler(onBack = onCancel)

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().systemBarsPadding().padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.scan_crop_hint), style = MaterialTheme.typography.bodyMedium)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(image) {
                        var dragged = 0
                        detectDragGestures(
                            onDragStart = { touch ->
                                val (origin, size) = fittedArea(Size(this.size.width.toFloat(), this.size.height.toFloat()), image, 24.dp.toPx())
                                dragged = corners.indices.minBy {
                                    val point = Offset(origin.x + corners[it].x * size.width, origin.y + corners[it].y * size.height)
                                    (point - touch).getDistanceSquared()
                                }
                            }
                        ) { change, amount ->
                            change.consume()
                            val (_, size) = fittedArea(Size(this.size.width.toFloat(), this.size.height.toFloat()), image, 24.dp.toPx())
                            corners = corners.mapIndexed { index, corner ->
                                if (index != dragged) corner else CropPoint(
                                    (corner.x + amount.x / size.width).coerceIn(0f, 1f),
                                    (corner.y + amount.y / size.height).coerceIn(0f, 1f)
                                )
                            }
                        }
                    }
            ) {
                val (origin, fitted) = fittedArea(size, image, 24.dp.toPx())
                drawImage(
                    image = preview,
                    dstOffset = IntOffset(origin.x.toInt(), origin.y.toInt()),
                    dstSize = IntSize(fitted.width.toInt(), fitted.height.toInt())
                )
                val points = corners.map { Offset(origin.x + it.x * fitted.width, origin.y + it.y * fitted.height) }
                val outline = Path().apply {
                    moveTo(points[0].x, points[0].y)
                    points.drop(1).forEach { lineTo(it.x, it.y) }
                    close()
                }
                val line = if (valid) accent else Color.Red
                drawPath(outline, line, style = Stroke(width = 2.dp.toPx()))
                points.forEach {
                    drawCircle(Color.White, radius = 12.dp.toPx(), center = it)
                    drawCircle(line, radius = 9.dp.toPx(), center = it)
                }
            }
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.scan_brightness), style = MaterialTheme.typography.bodyMedium)
                Slider(value = brightness, onValueChange = { brightness = it }, enabled = !isBusy, modifier = Modifier.weight(1f))
            }
            if (enhancement != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = enhancement.grayscale,
                        onClick = { onEnhancement(enhancement.copy(grayscale = !enhancement.grayscale)) },
                        enabled = !isBusy,
                        label = { Text(stringResource(R.string.crop_grayscale)) }
                    )
                    FilterChip(
                        selected = enhancement.contrast,
                        onClick = { onEnhancement(enhancement.copy(contrast = !enhancement.contrast)) },
                        enabled = !isBusy,
                        label = { Text(stringResource(R.string.crop_contrast)) }
                    )
                    FilterChip(
                        selected = enhancement.sharpen,
                        onClick = { onEnhancement(enhancement.copy(sharpen = !enhancement.sharpen)) },
                        enabled = !isBusy,
                        label = { Text(stringResource(R.string.crop_sharpen)) }
                    )
                }
            }
            if (detectedCorners != null) {
                TextButton(onClick = { corners = detectedCorners }, enabled = !isBusy && corners != detectedCorners) {
                    Text(stringResource(R.string.crop_find_edges))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onCancel, enabled = !isBusy) { Text(stringResource(R.string.scan_crop_cancel)) }
                OutlinedButton(onClick = onRotate, enabled = !isBusy) { Text(stringResource(R.string.scan_crop_rotate)) }
                Button(onClick = { onConfirm(corners, brightness) }, enabled = valid && !isBusy) {
                    Text(stringResource(R.string.scan_crop_use))
                }
            }
        }
    }
}
