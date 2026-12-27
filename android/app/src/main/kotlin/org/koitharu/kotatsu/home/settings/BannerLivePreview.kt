package org.koitharu.kotatsu.home.settings

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.model.MangaSource
import org.koitharu.kotatsu.core.util.ext.isRemoteCoverUrl
import org.koitharu.kotatsu.core.util.ext.mangaCoverDiskCacheKey
import org.koitharu.kotatsu.core.util.ext.mangaSourceExtra
import org.koitharu.kotatsu.home.ui.model.HeroSnap
import org.koitharu.kotatsu.home.ui.model.HomeBannerStyle
import java.util.Locale
import kotlin.math.abs

/** Width, in dp, of the phone screen the preview is laid out for. Everything inside uses Home's real dp and sp. */
private const val REFERENCE_WIDTH = 360f
private const val ROTATE_MS = 5000L

/**
 * The real Home banner, drawn live in the settings screen. It uses the same sizes, shapes, scrims and
 * badges as Home and the covers Home last showed, so what you see here is what Home will look like.
 * It turns pages by itself when auto-rotate is on, panels can be tapped to promote them and the Spotlight
 * cards can be swiped, exactly as on Home.
 *
 * It is laid out at [REFERENCE_WIDTH] and scaled down to fit the card, so nothing is re-measured by eye.
 */
@Composable
internal fun BannerLivePreview(

	style: HomeBannerStyle,
	items: List<HeroSnap>,
	autoRotate: Boolean,
	anime: Boolean,
	modifier: Modifier = Modifier,
) {
	val shown = remember(items) { items.ifEmpty { sampleItems() } }
	var index by remember(shown) { mutableIntStateOf(0) }

	// Same cadence as Home: a page every five seconds, except Spotlight which is swiped
	LaunchedEffect(autoRotate, style, shown.size) {
		if (!autoRotate || style == HomeBannerStyle.SPOTLIGHT || shown.size < 2) return@LaunchedEffect
		while (true) {
			delay(ROTATE_MS)
			index = (index + 1) % shown.size
		}
	}

	BoxWithConstraints(modifier.fillMaxWidth().animateContentSize()) {
		val scale = maxWidth.value / REFERENCE_WIDTH
		val outer = LocalDensity.current
		// Lay the banner out at phone width and let the density do the scaling, so dp and sp both shrink together
		val scaled = Density(outer.density * scale, outer.fontScale)
		CompositionLocalProvider(LocalDensity provides scaled) {
			Box(Modifier.width(REFERENCE_WIDTH.dp)) {
				Crossfade(targetState = style, label = "banner-style") { current ->
					when (current) {
						HomeBannerStyle.PANELS -> PanelsPreview(shown, index, anime) { index = it }
						HomeBannerStyle.CARD -> CardPreview(shown, index)
						HomeBannerStyle.SPOTLIGHT -> SpotlightPreview(shown, autoRotate)
						HomeBannerStyle.EDGE -> EdgePreview(shown, index)
						HomeBannerStyle.LANDSCAPE -> LandscapePreview(shown, index)
					}
				}
			}
		}
	}
}


// ---- Edge ------------------------------------------------------------------------------------

@Composable
private fun EdgePreview(items: List<HeroSnap>, index: Int) {
	val n = items.size
	val main = items[index % n]
	Box(Modifier.fillMaxWidth().height(494.dp).background(Color.Black)) {
        Crossfade(targetState = main, label = "artwork") { cover ->
            Cover(cover, Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color(0x64000000), .21f to Color(0x12000000),
            .45f to Color(0x3A000000), .67f to Color(0x90000000),
            .85f to Color(0xD9000000), 1f to Color.Black)))
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp, vertical = 17.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(main.title, color = Color.White, fontSize = 32.sp, lineHeight = 36.sp,
                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text(main.genres.take(3).joinToString(" · ").ifEmpty { main.badge ?: "#${index+1} TRENDING" }.uppercase(),
                color = Color(0xCCFFFFFF), fontSize = 10.sp, maxLines = 1, letterSpacing = 1.5.sp,
                modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(24.dp))
            Box(Modifier.size(154.dp, 52.dp).background(Color.White, RoundedCornerShape(26.dp)),
                contentAlignment = Alignment.Center) {
                Text(androidx.compose.ui.res.stringResource(R.string.home_edge_details), color = Color.Black,
                    fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Row(Modifier.padding(top = 38.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(n) { i ->
                    Box(Modifier.size(if (i == index) 18.dp else 6.dp, 6.dp)
                        .background(if (i == index) Color.White else Color(0x66FFFFFF), CircleShape))
                }
            }
        }
    }
}

// ---- Panels ---------------------------------------------------------------------------------

@Composable
private fun PanelsPreview(items: List<HeroSnap>, index: Int, anime: Boolean, onPromote: (Int) -> Unit) {
	val n = items.size
	val main = items[index % n]
	val side1 = if (n > 1) items[(index + 1) % n] else null
	val side2 = if (n > 2) items[(index + 2) % n] else null
	val badge = main.badge ?: "#${(index % n) + 1} TRENDING"

	Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
		Row(
			Modifier
				.fillMaxWidth()
				.aspectRatio(1f / 1.10f),
		) {
			// Featured panel
			Panel(Modifier.weight(0.59f).fillMaxHeight().padding(end = 4.dp)) {
				Cover(main, Modifier.fillMaxSize())
				Box(
					Modifier
						.fillMaxWidth()
						.height(200.dp)
						.align(Alignment.BottomCenter)
						.background(Brush.verticalGradient(listOf(Color(0x00000000), Color(0xE6000000)))),
				)
				Text(
					text = badge,
					color = Color.Black,
					fontSize = 11.sp,
					fontWeight = FontWeight.Bold,
					letterSpacing = 0.08.em(),
					modifier = Modifier
						.align(Alignment.TopStart)
						.background(Color.White, RoundedCornerShape(18.dp))
						.padding(horizontal = 12.dp, vertical = 5.dp),
				)
				Box(
					Modifier
						.align(Alignment.TopEnd)
						.padding(10.dp)
						.size(40.dp)
						.background(Color(0x66000000), CircleShape),
					contentAlignment = Alignment.Center,
				) {
					Icon(painterResource(R.drawable.ic_info), null, tint = Color.White, modifier = Modifier.size(24.dp))
				}
				Column(
					Modifier
						.align(Alignment.BottomStart)
						.fillMaxWidth()
						.padding(start = 16.dp, end = 76.dp, bottom = 18.dp),
				) {
					Text(
						text = main.title,
						color = Color.White,
						fontSize = 20.sp,
						fontWeight = FontWeight.Bold,
						maxLines = 3,
						overflow = TextOverflow.Ellipsis,
					)
					Text(
						text = main.genres.firstOrNull()?.uppercase().orEmpty(),
						color = Color(0xB3FFFFFF),
						fontSize = 11.sp,
						letterSpacing = 0.12.em(),
						maxLines = 1,
						modifier = Modifier.padding(top = 4.dp),
					)
				}
				Box(
					Modifier
						.align(Alignment.BottomEnd)
						.padding(12.dp)
						.size(52.dp)
						.background(Color.White, RoundedCornerShape(18.dp)),
					contentAlignment = Alignment.Center,
				) {
					Icon(
						painterResource(if (anime) R.drawable.ic_play else R.drawable.ic_read),
						null,
						tint = Color.Black,
						modifier = Modifier.size(24.dp),
					)
				}
			}
			// Two small panels: the next titles, tapping one promotes it like on Home
			Column(Modifier.weight(0.41f).fillMaxHeight().padding(start = 4.dp)) {
				if (side1 != null) {
					Panel(
						Modifier.weight(1f).fillMaxWidth().padding(bottom = 4.dp).clickable { onPromote((index + 1) % n) },
					) { Cover(side1, Modifier.fillMaxSize()) }
				} else Spacer(Modifier.weight(1f))
				if (side2 != null) {
					Panel(
						Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp).clickable { onPromote((index + 2) % n) },
					) { Cover(side2, Modifier.fillMaxSize()) }
				} else Spacer(Modifier.weight(1f))
			}
		}
	}
}

/** Rounded cover with a subtle rim. */
@Composable
private fun Panel(modifier: Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
	Box(
		modifier
			.clip(RoundedCornerShape(18.dp))
			.background(MaterialTheme.colorScheme.surfaceContainerHigh)
			.border(BorderStroke(1.dp, Color(0x40FFFFFF)), RoundedCornerShape(18.dp)),
		content = content,
	)
}

// ---- Card -----------------------------------------------------------------------------------

@Composable
private fun CardPreview(items: List<HeroSnap>, index: Int) {
	val n = items.size
	val main = items[index % n]
	val badge = (main.badge ?: "#${(index % n) + 1} TRENDING") +
		(main.rating?.takeIf { it > 0f }?.let { "   \u2605 " + String.format(Locale.US, "%.1f", it) }.orEmpty())

	Box(
		Modifier
			.fillMaxWidth()
			.padding(horizontal = 16.dp, vertical = 8.dp)
			.height(340.dp)
			.clip(RoundedCornerShape(28.dp))
			.background(Color.Black),
	) {
		// Wide art when there is some, otherwise the cover zoomed and blurred, as Home does
		if (org.koitharu.kotatsu.home.ui.model.hasDistinctArt(main.coverUrl, main.bannerUrl)) {
			Cover(main, Modifier.fillMaxSize(), useBanner = true)
		} else {
			Cover(main, Modifier.fillMaxSize(), useBanner = false)
		}
		Box(
			Modifier
				.fillMaxSize()
				.background(
					Brush.verticalGradient(
						0f to Color(0x00000000),
						0.59f to Color(0x98000000),
						1f to Color(0xF2000000),
					),
				),
		)
		Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Bottom) {
			Box(
				Modifier
					.size(width = 124.dp, height = 186.dp)
					.shadow(8.dp, RoundedCornerShape(16.dp))
					.clip(RoundedCornerShape(16.dp)),
			) { Cover(main, Modifier.fillMaxSize()) }
			Column(Modifier.weight(1f).padding(start = 16.dp)) {
				Text(
					text = badge,
					color = MaterialTheme.colorScheme.primary,
					fontSize = 12.sp,
					fontWeight = FontWeight.Bold,
					letterSpacing = 0.06.em(),
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
				Text(
					text = main.title,
					color = Color.White,
					fontSize = 22.sp,
					fontWeight = FontWeight.Bold,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier.padding(top = 4.dp),
				)
				Text(
					text = main.genres.take(3).joinToString(" \u00b7 "),
					color = Color(0xB3FFFFFF),
					fontSize = 14.sp,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier.padding(top = 4.dp),
				)
				Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
					repeat(n) { i ->
						val on = i == index % n
						Box(
							Modifier
								.size(width = if (on) 18.dp else 6.dp, height = 6.dp)
								.background(if (on) Color.White else Color(0x66FFFFFF), RoundedCornerShape(18.dp)),
						)
					}
				}
			}
		}
	}
}

// ---- Landscape -------------------------------------------------------------------------------

@Composable
private fun LandscapePreview(items: List<HeroSnap>, index: Int) {
	val n = items.size
	val main = items[index % n]
	val colors = MaterialTheme.colorScheme
	val hasBanner = org.koitharu.kotatsu.home.ui.model.hasDistinctArt(main.coverUrl, main.bannerUrl)
	val snippet = main.description?.trim()?.takeIf { it.isNotEmpty() }
		?: main.genres.take(3).joinToString(" · ").takeIf { it.isNotEmpty() }

	Column(
		modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.clip(RoundedCornerShape(32.dp))
				.background(colors.surfaceContainerHigh.copy(alpha = 0.85f))
				.padding(bottom = 12.dp),
		) {
			Crossfade(targetState = main, label = "landscape-art") { art ->
				Cover(
					art,
					modifier = Modifier
						.fillMaxWidth()
						.aspectRatio(16f / 9f)
						.clip(RoundedCornerShape(32.dp))
						.then(if (hasBanner) Modifier else Modifier.blur(12.dp)),
					useBanner = hasBanner,
				)
			}
			Row(
				modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Text(
					text = main.title,
					color = colors.onSurface,
					fontSize = 18.sp,
					fontWeight = FontWeight.Bold,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier.weight(1f),
				)
				main.rating?.takeIf { it > 0f }?.let { score ->
					Text(
						text = "★ " + String.format(Locale.US, "%.1f", score),
						color = colors.onSecondaryContainer,
						fontSize = 12.sp,
						fontWeight = FontWeight.Bold,
						modifier = Modifier
							.clip(CircleShape)
							.background(colors.secondaryContainer)
							.padding(horizontal = 10.dp, vertical = 4.dp),
					)
				}
			}
			if (snippet != null) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 12.dp)
						.clip(RoundedCornerShape(24.dp))
						.background(colors.surfaceContainerHighest)
						.padding(horizontal = 14.dp, vertical = 10.dp),
					verticalAlignment = Alignment.Bottom,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						text = snippet,
						color = colors.onSurfaceVariant,
						fontSize = 12.5.sp,
						lineHeight = 17.sp,
						maxLines = 3,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier.weight(1f),
					)
					Text(
						text = "↗",
						color = colors.onSurface,
						fontSize = 14.sp,
						fontWeight = FontWeight.Bold,
					)
				}
			}
		}
		Row(
			modifier = Modifier.padding(top = 10.dp),
			horizontalArrangement = Arrangement.spacedBy(5.dp),
		) {
			repeat(n) { i ->
				val on = i == index % n
				Box(
					Modifier
						.size(width = if (on) 18.dp else 6.dp, height = 6.dp)
						.background(if (on) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.35f), CircleShape),
				)
			}
		}
	}
}

// ---- Spotlight ------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpotlightPreview(items: List<HeroSnap>, autoRotate: Boolean) {
	val pages = if (items.size > 1) items.size * 501 else 1
    val pagerState = rememberPagerState(initialPage = if (pages == 1) 0 else items.size * 250, pageCount = { pages })
	LaunchedEffect(autoRotate, pages) {
        if (autoRotate && pages > 1) while (true) {
            delay(ROTATE_MS)
            if (!pagerState.isScrollInProgress) pagerState.animateScrollToPage((pagerState.currentPage + 1) % pages)
        }
    }
    HorizontalPager(
        state = pagerState,
		pageSize = PageSize.Fixed(264.dp),
		contentPadding = PaddingValues(horizontal = (REFERENCE_WIDTH.dp - 264.dp) / 2),
		modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
	) { page ->
		val item = items[page % items.size]
		// The centred card is full size; the ones peeking in shrink and fade, as on Home
		val distance = abs((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
		Column(
			Modifier
				.graphicsLayer {
					val s = 1f - 0.12f * distance
					scaleX = s
					scaleY = s
					alpha = 1f - 0.45f * distance
				}
				.padding(horizontal = 8.dp)
				.padding(10.dp),
		) {
			Box(Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(28.dp))) {
				Cover(item, Modifier.fillMaxSize())
			}
			Row(Modifier.fillMaxWidth().padding(top = 12.dp, start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
				Text(
					text = item.title,
					style = MaterialTheme.typography.titleMedium,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier.weight(1f),
				)
				item.rating?.takeIf { it > 0f }?.let {
					Text(
						text = String.format(Locale.US, "\u2605 %.1f", it),
						style = MaterialTheme.typography.labelLarge,
						modifier = Modifier
							.padding(start = 8.dp)
							.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp))
							.padding(horizontal = 12.dp, vertical = 8.dp),
					)
				}
			}
			Row(
				Modifier
					.fillMaxWidth()
					.padding(top = 12.dp)
					.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp))
					.padding(14.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(
					text = item.description?.take(120) ?: item.genres.take(3).joinToString(" \u00b7 "),
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier.weight(1f),
				)
				Icon(
					painterResource(R.drawable.ic_arrow_forward),
					null,
					tint = MaterialTheme.colorScheme.onSurface,
					modifier = Modifier.padding(start = 8.dp).size(20.dp).rotate(-45f),
				)
			}
		}
	}
}

// ---- Shared bits ----------------------------------------------------------------------------

/**
 * A cover image, loaded the way Home loads it (a source cover needs its source's headers and shares one cache
 * slot per title, so the covers Home already fetched show here without another download). While it loads, or
 * when it cannot (no connection), a tinted tile with the title's initial stands in.
 */
@Composable
private fun Cover(item: HeroSnap, modifier: Modifier, useBanner: Boolean = false) {
	val context = LocalContext.current
	val url = if (useBanner) item.bannerUrl?.takeIf { it.isNotBlank() } ?: item.coverUrl else item.coverUrl
	val placeholder: @Composable () -> Unit = {
		Box(
			Modifier
				.fillMaxSize()
				.background(
					Brush.linearGradient(
						listOf(
							MaterialTheme.colorScheme.primaryContainer,
							MaterialTheme.colorScheme.tertiaryContainer,
						),
					),
				),
			contentAlignment = Alignment.Center,
		) {
			Text(
				text = item.title.take(1).uppercase(),
				color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.55f),
				fontSize = 40.sp,
				fontWeight = FontWeight.Bold,
			)
		}
	}
	if (url == null) {
		Box(modifier) { placeholder() }
		return
	}
	val request = remember(url, item.mangaId, item.sourceName) {
		ImageRequest.Builder(context).data(url).apply {
			val sourceName = item.sourceName
			if (sourceName != null && url == item.coverUrl) {
				mangaSourceExtra(MangaSource(sourceName))
				val id = item.mangaId
				if (id != null && isRemoteCoverUrl(url)) diskCacheKey(mangaCoverDiskCacheKey(id))
			}
		}.build()
	}
	SubcomposeAsyncImage(
		model = request,
		contentDescription = null,
		contentScale = ContentScale.Crop,
		modifier = modifier,
		loading = { placeholder() },
		error = { placeholder() },
	)
}

/** Letter spacing in em, as the XML layouts use it. */
private fun Double.em() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Em)

/** Shown before Home has loaded any titles (first launch, offline): tinted tiles with sample names. */
private fun sampleItems() = listOf(
	HeroSnap("Sample title", null, null, listOf("Action", "Fantasy"), null, 8.4f, "A short synopsis of the featured title appears here."),
	HeroSnap("Another series", null, null, listOf("Drama", "Romance"), null, 7.9f, "The next title in the banner."),
	HeroSnap("Third pick", null, null, listOf("Comedy", "Slice of life"), null, 8.1f, "Swipe or wait to see the next one."),
	HeroSnap("Fourth pick", null, null, listOf("Mystery", "Thriller"), null, 7.6f, "More titles follow."),
)
