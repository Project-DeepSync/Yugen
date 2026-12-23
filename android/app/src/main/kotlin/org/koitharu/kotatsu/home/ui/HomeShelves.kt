package org.koitharu.kotatsu.home.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.snapping.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import org.koitharu.kotatsu.core.model.titleResId
import org.koitharu.kotatsu.core.model.isAnimeSource
import org.koitharu.kotatsu.core.util.ext.mangaExtra
import org.koitharu.kotatsu.core.util.ext.stableMangaCoverKey
import org.koitharu.kotatsu.home.ui.model.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun HomeShelf(items: List<HomePoster>, style: ShelfStyle, getsu: Boolean,
    heroes: Map<String, HeroItem>, resolve: suspend (HomePoster) -> HomePoster, open: (HomePoster) -> Unit) {
    if (items.isEmpty()) return
    val wide = items.first().resume != null
    val variant = if (getsu) ShelfStyle.UNCONTAINED else style
    val hero = variant == ShelfStyle.HERO
    val pill = variant == ShelfStyle.PILL
    val morph = pill || variant == ShelfStyle.MULTI
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val watching = items.first().resume?.watching == true
        val gap = if (wide) 16.dp else 10.dp
        val width = when {
            wide -> minOf(maxWidth * .70f, 360.dp)
            getsu -> (maxWidth - 48.dp) / 3
            morph -> 148.dp
            variant == ShelfStyle.TONAL -> 140.dp
            else -> 128.dp
        }
        val shape = RoundedCornerShape(when {
            getsu -> 0.dp
            wide && !morph -> 12.dp
            pill || (morph && wide) -> 28.dp
            morph -> 24.dp
            variant == ShelfStyle.TONAL -> if (wide) 18.dp else 14.dp
            hero -> if (wide) 22.dp else 20.dp
            wide -> 20.dp
            else -> 18.dp
        })
        val state = rememberLazyListState()
        val ctx = LocalContext.current
        if (watching) {
            LaunchedEffect(state, items) {
                snapshotFlow { state.firstVisibleItemIndex }.distinctUntilChanged().collect { first ->
                    for (index in first + 2..first + 3) {
                        val next = items.getOrNull(index) ?: break
                        if (next.trackerEntry != null) launch {
                            val url = resolve(next).resume?.still ?: return@launch
                            coil3.SingletonImageLoader.get(ctx).enqueue(ImageRequest.Builder(ctx).data(url).build())
                        }
                    }
                }
            }
        }
        val step = with(LocalDensity.current) { (width + gap).toPx() }
        val fling = if (hero || morph) rememberSnapFlingBehavior(state, SnapPosition.Start)
            else androidx.compose.foundation.gestures.ScrollableDefaults.flingBehavior()
        val end = if (hero || morph) maxOf(16.dp, maxWidth - width - 16.dp) else 16.dp
        LazyRow(state = state, contentPadding = PaddingValues(start = 16.dp, end = end),
            horizontalArrangement = Arrangement.spacedBy(gap), flingBehavior = fling) {
            itemsIndexed(items) { index, item -> key(item.key) {
                val offset = if (morph || hero) index - state.firstVisibleItemIndex -
                    state.firstVisibleItemScrollOffset / step else 0f
                val focus = (1f - kotlin.math.abs(offset)).coerceIn(0f, 1f)
                // Keep the departing cell full-size so the scroll distance stays constant.
                val size = when {
                    !morph -> width
                    wide -> androidx.compose.ui.unit.lerp(width, if (pill) 74.dp else 78.dp, offset.coerceIn(0f,1f))
                    else -> width - 42.dp * offset.coerceIn(0f,2f)
                }
                val fade = if (!morph) 1f else if (wide) focus else ((size.value - 54f) / 42f).coerceIn(0f,1f)
                val modifier = Modifier.width(size).graphicsLayer {
                    scaleX = if (hero) .93f + .07f * focus else 1f
                    scaleY = scaleX
                    alpha = if (hero) .76f + .24f * focus else 1f
                }
                val shown by key(item) {
                    produceState<HomePoster?>(null) {
                        value = if (item.resume?.watching == true) resolve(item) else item
                    }
                }
                Tile(shown ?: item, width, variant, getsu, shape, heroes[item.title], modifier, open, hero && focus > .5f, fade, resolving = shown == null, sourceImage = item.resume?.still != null)
            } }
        }
    }
}

@Composable
private fun Tile(item: HomePoster, fullWidth: Dp, style: ShelfStyle, getsu: Boolean, shape: Shape,
    hero: HeroItem?, modifier: Modifier, open: (HomePoster) -> Unit, focused: Boolean, fade: Float, grid: Boolean = false, resolving: Boolean = false, sourceImage: Boolean = false) {
    val info = item.resume
    val watch = info?.watching == true
    val tonal = style == ShelfStyle.TONAL
    val pill = style == ShelfStyle.PILL
    val ink = if (tonal) Color.White else MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val gold = Color(0xFFFFC459)
    val score = item.rating?.takeIf { it > 0 }?.let { "★ %.1f".format(it) }
    val context = LocalContext.current
    val manga = item.manga
    val banner = hero?.bannerUrl?.takeIf { hasDistinctArt(item.coverUrl, it) }
    @Composable fun art(url: String?, mod: Modifier) {
        val request = remember(url, manga) {
            ImageRequest.Builder(context).data(url).apply {
                if (url != banner) {
                    mangaExtra(manga)
                    stableMangaCoverKey(manga, url)
                }
            }.build()
        }
        AsyncImage(request, null, mod, contentScale = ContentScale.Crop)
    }
    @Composable fun line(text: String, size: Int, color: Color, bold: Boolean = false, lines: Int = 1, mod: Modifier = Modifier) {
        Text(text, modifier = mod.alpha(fade), color = color, fontSize = size.sp, lineHeight = (size + 4).sp,
            fontFamily = if (getsu && size <= 12) FontFamily.Monospace else null,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
    val container = RoundedCornerShape(if (info == null) 20.dp else 24.dp)
    val surface = if (tonal) Modifier.clip(container).background(Color(0xFF141418))
        .border(1.dp, Color(0xFF2A2A32), container).padding(7.dp) else Modifier
    Column(modifier.then(surface).clickable { open(item) }) {
        val frame = when {
            grid -> Modifier.aspectRatio(2f / 3f)
            // Reading and watching cards share one 16:9 frame
            info != null -> Modifier.height(fullWidth * .5625f)
            // Posters keep a book-cover 2:3; a fixed height stays steady while morph styles shrink
            else -> Modifier.height((if (tonal) fullWidth - 14.dp else fullWidth) * 1.5f)
        }
        val rim = when { focused -> Modifier.border(1.dp, Color(0x8CD0BCFF), shape)
            getsu -> Modifier.border(1.dp, Color(0x668F96A1), shape)
            else -> Modifier }
        Box(Modifier.fillMaxWidth().then(frame).clip(shape).then(rim).background(Color(0xFF18191E))) {
            val reading = info != null && !watch
            
            val blur = reading && banner == null
            if (watch) {
                org.koitharu.kotatsu.anime.EpisodeThumbnail(
                    info.still?.takeUnless { it == banner }, resolving, item.coverUrl, item.title, manga, sourceImage, getsu,
                )
            } else art((if (reading) banner else null) ?: item.coverUrl,
                Modifier.fillMaxSize().then(if (blur) Modifier.scale(1.22f).blur(20.dp) else Modifier))
            if (reading || (pill && info == null)) {
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent,Color(0xEB000000)))))
            }
            if (info != null && !watch && fade > .5f) {
                Row(Modifier.fillMaxSize().alpha(fade).padding(12.dp), verticalAlignment = Alignment.Bottom) {
                    art(item.coverUrl, Modifier.fillMaxHeight().aspectRatio(2f / 3f).clip(RoundedCornerShape(if (getsu) 0.dp else 12.dp)))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f).padding(bottom = 5.dp)) {
                        line(item.title, 16, Color.White, true, 3)
                        if (score != null) line(score, 11, gold, true)
                    }
                }
            } else if (watch && pill && info != null) {
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    line(info.episode.orEmpty().ifBlank { item.title }, 14, Color.White, true)
                    line(info.label + " · " + item.title, 12, Color.LightGray)
                }
            } else if (info == null) {
                @Composable fun badge(text: String, where: Alignment, color: Color = Color.White) {
                    line(text, 11, color, true, mod = Modifier.align(where).padding(if (getsu) 1.dp else 7.dp)
                        .background(Color(0xCB08090E), RoundedCornerShape(if (getsu) 0.dp else 9.dp)).padding(6.dp, 3.dp))
                }
                if (score != null) badge(score, if (getsu) Alignment.TopStart else Alignment.TopEnd, if (getsu) gold else Color.White)
                if (item.newCount > 0) badge("${item.newCount} new", if (getsu) Alignment.TopEnd else Alignment.TopStart)
                val chapter = if (manga?.source?.isAnimeSource == true || item.trackerEntry?.isAnime == true) "Ep" else "Ch"
                if (item.chapter > 0) badge("$chapter ${item.chapter}", if (pill) Alignment.CenterStart else Alignment.BottomStart)
                if (pill) line(item.title, 13, Color.White, true, 2, Modifier.align(Alignment.BottomStart).padding(14.dp))
            }
            if (info != null && info.progress > 0f && fade > .5f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF))) {
                    Box(Modifier.fillMaxWidth(info.progress.coerceIn(0f,1f)).fillMaxHeight().background(accent))
                }
            }
        }
        if (pill && (info == null || watch)) return@Column
        Spacer(Modifier.height(if (watch) 10.dp else 7.dp))
        if (info == null) {
            line(item.title, 14, ink, getsu, 2, Modifier.heightIn(min = 36.dp))
        } else {
            line(if (watch) info.episode.orEmpty().ifBlank { item.title } else info.label, 15, ink, true)
            if (watch) Row(Modifier.padding(top = 5.dp)) {
                val count = if (info.count > 0 && info.label != "Continue") "/${info.count}" else ""
                line(info.label + count + if (info.episode.isNullOrBlank()) "" else " - " + item.title, 13, ink.copy(alpha=.72f), mod = Modifier.weight(1f).padding(end = 8.dp))
                if (info.duration > 0) line("${(info.duration + 30000) / 60000}m", 12, ink.copy(alpha=.65f))
            } else if (manga?.state != null) {
                manga.state?.let { line(stringResource(it.titleResId), 13, ink.copy(alpha=.72f)) }
            } else if (item.trackerEntry != null) {
                line(stringResource(item.trackerEntry.service.titleResId), 13, ink.copy(alpha=.72f))
            }
            if (tonal) line("▶  Resume", 14, accent, true, mod = Modifier.padding(6.dp))
        }
    }
}

@Composable
internal fun ShelfPage(title: String, items: List<HomePoster>, getsu: Boolean,
    back: () -> Unit, open: (HomePoster) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(if (getsu) 0.dp else 18.dp)
    val density = LocalDensity.current
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val scrolled by remember { derivedStateOf { grid.firstVisibleItemIndex != 0 || grid.firstVisibleItemScrollOffset > 0 } }
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = back, modifier = Modifier.background(colors.surfaceContainerHigh,
                    RoundedCornerShape(if (getsu) 2.dp else 24.dp))) {
                    Icon(androidx.compose.ui.res.painterResource(org.koitharu.kotatsu.R.drawable.ic_arrow_back),
                        stringResource(org.koitharu.kotatsu.R.string.back))
                }
                Text(if (getsu) title.uppercase() else title, modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontFamily = if (getsu) FontFamily.Monospace else null)
                Text(items.size.toString(), color = colors.onSurfaceVariant, fontSize = 14.sp,
                    modifier = Modifier.padding(end = 6.dp))
            }
            if (scrolled || getsu) HorizontalDivider(color = colors.outlineVariant)
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val columns = ((maxWidth.value - 20) / 112).toInt().coerceIn(2, 8)
                val width = (maxWidth - 32.dp - 12.dp * (columns - 1)) / columns
                val bottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                    columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(columns), state = grid,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottom + 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(items.size) { index ->
                        Tile(items[index], width, ShelfStyle.UNCONTAINED, getsu, shape, null,
                            Modifier.fillMaxWidth(), open, false, 1f, true)
                    }
                }
            }
        }
    }
}
