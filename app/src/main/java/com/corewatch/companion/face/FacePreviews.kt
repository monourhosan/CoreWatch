package com.corewatch.companion.face

import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

/** Face pictures, decoded in the background when they are first shown and then kept (about 60 KB each). */
object FacePreviews {
    /** Width / height of the previews of this watch's faces (160 x 187), used until the picture is there. */
    const val ASPECT = 160f / 187f

    /** More than the library holds: with fewer, scrolling the gallery kept decoding the same pictures again. */
    private const val CAPACITY = 400

    private val cache = LruCache<MarketFaces.Face, ImageBitmap>(CAPACITY)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val decoder = Dispatchers.IO.limitedParallelism(3)

    fun cached(face: MarketFaces.Face): ImageBitmap? = cache.get(face)

    suspend fun load(face: MarketFaces.Face): ImageBitmap? = cached(face) ?: withContext(decoder) {
        cached(face) ?: runCatching { MarketFaces.preview(face.file).asImageBitmap() }.getOrNull()?.also { cache.put(face, it) }
    }
}

/** Decodes the pictures of [faces] one by one ahead of time, so the gallery scrolls without empty frames. */
suspend fun FacePreviews.warm(faces: List<MarketFaces.Face>) = faces.forEach { load(it) }

/** The picture of [face], or null while it is still being decoded. */
@Composable
fun rememberFacePreview(face: MarketFaces.Face): ImageBitmap? {
    var image by remember(face) { mutableStateOf(FacePreviews.cached(face)) }
    if (image == null) LaunchedEffect(face) { image = FacePreviews.load(face) }
    return image
}
