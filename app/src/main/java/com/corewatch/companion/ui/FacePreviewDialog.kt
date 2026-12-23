package com.corewatch.companion.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.corewatch.companion.face.FacePreviews
import com.corewatch.companion.face.MarketFaces
import com.corewatch.companion.face.rememberFacePreview

/**
 * Big preview of a face worn on a watch (strap, case, crown), shown before the face is sent.
 * [onDelete] is optional (only for imported faces).
 */
@Composable
fun FacePreviewDialog(
    face: MarketFaces.Face,
    installLabel: String = "Install on watch",
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 12.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(face.name, style = MaterialTheme.typography.headlineSmall)
                Text(
                    "This is how it will look on the watch",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    WatchMock(face)
                }
                Text(
                    "Takes about 15 seconds. Keep the watch near the phone; it restarts into the new face. " +
                        "Time, steps, heart rate and battery show live on the watch.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onInstall, modifier = Modifier.fillMaxWidth()) { Text(installLabel) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete") } else Spacer(Modifier.width(1.dp))
                    OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                }
            }
        }
    }
}

/** A drawn watch: straps, case, crown and the face image on the screen. */
@Composable
private fun WatchMock(face: MarketFaces.Face) {
    val bmp = rememberFacePreview(face)
    val strap = Brush.verticalGradient(listOf(Color(0xFF2B2B2E), Color(0xFF1A1A1C)))
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(110.dp).height(70.dp).clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(strap))
        Box(contentAlignment = Alignment.CenterEnd) {
            Box(
                Modifier
                    .width(250.dp)
                    .clip(RoundedCornerShape(52.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF8E8E93), Color(0xFF3A3A3C), Color(0xFF8E8E93))))
                    .padding(7.dp)
                    .clip(RoundedCornerShape(46.dp))
                    .background(Color.Black)
                    .padding(8.dp),
            ) {
                if (bmp != null) {
                    Image(
                        bmp, face.name,
                        Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height).clip(RoundedCornerShape(38.dp)),
                    )
                } else {
                    Box(Modifier.fillMaxWidth().aspectRatio(FacePreviews.ASPECT))
                }
            }
            Box(
                Modifier.padding(end = 0.dp).width(7.dp).height(46.dp)
                    .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                    .background(Color(0xFF636366))
                    .border(0.5.dp, Color(0xFF8E8E93), RoundedCornerShape(2.dp)),
            )
        }
        Box(Modifier.width(110.dp).height(70.dp).clip(RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)).background(strap))
    }
}
