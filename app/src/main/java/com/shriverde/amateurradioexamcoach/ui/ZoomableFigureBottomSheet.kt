package com.shriverde.amateurradioexamcoach.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.shriverde.amateurradioexamcoach.data.ExamQuestion
import java.io.IOException
import kotlin.math.min

@Composable
internal fun DiagramPreview(question: ExamQuestion) {
    val path = question.diagramAssetPath ?: return
    val reference = question.diagramAssetReference ?: return
    val context = LocalContext.current
    var showZoom by remember(question.id) { mutableStateOf(false) }
    val image = remember(path) {
        try {
            context.assets.open(path).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        } catch (_: IOException) {
            null
        }
    }
    if (image == null) {
        Text("The official diagram $reference is unavailable in this app build.")
        return
    }
    Image(
        bitmap = image,
        contentDescription = "Official NCVEC diagram $reference",
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
            .clickable(onClickLabel = "Open zoomable diagram") { showZoom = true },
    )
    if (showZoom) ZoomableFigureBottomSheet(reference, image, onDismiss = { showZoom = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ZoomableFigureBottomSheet(reference: String, image: ImageBitmap, onDismiss: () -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val reset = {
        zoom = 1f
        offset = Offset.Zero
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetGesturesEnabled = zoom <= 1f,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text("NCVEC figure $reference", style = MaterialTheme.typography.titleLarge)
            Text("Pinch to zoom. Drag to pan. Double-tap to reset.")
            BoxWithConstraints(
                Modifier.fillMaxWidth().fillMaxHeight(0.75f).clipToBounds(),
            ) {
                val viewportWidth = with(LocalDensity.current) { maxWidth.toPx() }
                val viewportHeight = with(LocalDensity.current) { maxHeight.toPx() }
                val fit = min(viewportWidth / image.width, viewportHeight / image.height)
                val transform = rememberTransformableState { zoomChange, panChange, _ ->
                    val previousZoom = zoom
                    zoom = (zoom * zoomChange).coerceIn(1f, 4f)
                    val proposed = offset * (zoom / previousZoom) + panChange
                    val maxX = ((image.width * fit * zoom - viewportWidth) / 2f).coerceAtLeast(0f)
                    val maxY = ((image.height * fit * zoom - viewportHeight) / 2f).coerceAtLeast(0f)
                    offset = Offset(proposed.x.coerceIn(-maxX, maxX), proposed.y.coerceIn(-maxY, maxY))
                }
                Image(
                    bitmap = image,
                    contentDescription = "Official NCVEC diagram $reference",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                        .pointerInput(reference) { detectTapGestures(onDoubleTap = { reset() }) }
                        .transformable(transform, canPan = { zoom > 1f }, lockRotationOnZoomPan = true)
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            }
            TextButton(onClick = reset, enabled = zoom > 1f) { Text("Reset zoom") }
        }
    }
}
