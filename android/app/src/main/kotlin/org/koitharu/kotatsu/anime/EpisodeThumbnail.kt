package org.koitharu.kotatsu.anime

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import org.koitharu.kotatsu.core.util.ext.mangaExtra
import org.koitharu.kotatsu.core.util.ext.mangaSourceExtra
import org.koitharu.kotatsu.core.util.ext.stableMangaCoverKey
import org.koitharu.kotatsu.parsers.model.Manga

@Composable
internal fun EpisodeThumbnail(
    still: String?, resolving: Boolean, cover: String?, title: String,
    manga: Manga?, sourceImage: Boolean, angular: Boolean,
    imageLoader: ImageLoader = coil3.SingletonImageLoader.get(LocalContext.current),
    allowCover: Boolean = false,
) {
    val context = LocalContext.current
    val image = still?.takeUnless { it.isBlank() || it == "null" || !allowCover && (it == cover ||
        it == manga?.coverUrl || it == manga?.largeCoverUrl) }
    key(image, manga?.id, title) {
        var failed by remember { mutableStateOf(false) }
        var ready by remember { mutableStateOf(false) }
        val fallback = (image == null && !resolving) || failed
        val reveal by animateFloatAsState(
            if (ready || (fallback && cover.isNullOrBlank())) 1f else 0f,
            tween(260, easing = LinearOutSlowInEasing), label = "Artwork reveal",
        )
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (image != null && !failed) {
                val request = remember(sourceImage) {
                    ImageRequest.Builder(context).data(image).apply {
                        if (sourceImage) mangaSourceExtra(manga?.source)
                    }.build()
                }
                AsyncImage(request, null, imageLoader, Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop, onSuccess = { ready = true }, onError = { failed = true })
            }
            if (fallback) {
                val poster = remember(cover) {
                    ImageRequest.Builder(context).data(cover).mangaExtra(manga).stableMangaCoverKey(manga, cover).build()
                }
                AsyncImage(poster, null, imageLoader, Modifier.fillMaxSize().scale(1.22f).blur(20.dp),
                    contentScale = ContentScale.Crop, onSuccess = { ready = true }, onError = { ready = true })
                Row(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .48f)).padding(12.dp),
                    verticalAlignment = Alignment.Bottom) {
                    if (!cover.isNullOrBlank()) {
                        AsyncImage(poster, null, imageLoader,
                            Modifier.fillMaxHeight().aspectRatio(2f / 3f).graphicsLayer {
                                scaleX = .94f + .06f * reveal
                                scaleY = scaleX
                            }.clip(RoundedCornerShape(if (angular) 0.dp else 12.dp)),
                            contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(14.dp))
                    }
                    Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                        lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
            if (reveal < 1f) {
                val pulse = rememberInfiniteTransition(label = "Episode thumbnail")
                    .animateFloat(0f, .10f, infiniteRepeatable(tween(760), RepeatMode.Reverse), label = "Pulse")
                Box(Modifier.fillMaxSize().drawBehind {
                    drawRect(Color(pulse.value, pulse.value, pulse.value, 1f - reveal))
                })
            }
        }
    }
}
