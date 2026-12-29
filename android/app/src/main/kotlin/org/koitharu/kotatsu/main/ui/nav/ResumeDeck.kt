package org.koitharu.kotatsu.main.ui.nav

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.ContinueStyle
import org.koitharu.kotatsu.core.util.ext.mangaExtra
import org.koitharu.kotatsu.core.util.ext.stableMangaCoverKey

@Composable
private fun Panel(modifier: Modifier, base: Color, glass: Boolean, tint: Color = Color.Transparent, pill: Boolean = false,
	content: @Composable ColumnScope.() ->Unit) {
	val shape = if (pill) CircleShape else RoundedCornerShape(28.dp)
	val ink = MaterialTheme.colorScheme.onSurface
	Box(modifier.clip(shape).border(1.dp, ink.copy(alpha=.15f), shape)) {
		DockGlass(glass, shape, Modifier.matchParentSize())
		Spacer(Modifier.matchParentSize().background(base.copy(alpha=if(glass) .60f else 1f))
			.background(Brush.verticalGradient(listOf(tint, Color.Transparent))))
		CompositionLocalProvider(LocalContentColor provides ink) {
			Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,content=content)
		}
	}
}

@Composable
private fun ResumeArt(item: DockResume, size: Dp, round: Boolean, sample: ((Color)->Unit)?) {
	val ctx = LocalContext.current
	val cs = MaterialTheme.colorScheme
	val manga = item.manga
	Box(Modifier.size(size).clip(if(round) CircleShape else RoundedCornerShape(12.dp))
		.background(cs.primaryContainer), contentAlignment=Alignment.Center) {
		Text(item.title.take(1),color=cs.onPrimaryContainer,fontWeight=FontWeight.Bold)
		if (manga != null) {
			val model = remember(manga) {
				ImageRequest.Builder(ctx).data(manga.coverUrl).mangaExtra(manga)
					.stableMangaCoverKey(manga,manga.coverUrl).allowHardware(false).build()
			}
			AsyncImage(model,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,onSuccess={ result ->
				if(sample!=null) {
					val bitmap=result.result.image.toBitmap()
					var best=0f
					var color=cs.primary
					for(y in 1..5) for(x in 1..5) {
						val pixel=Color(bitmap.getPixel(bitmap.width*x/6,bitmap.height*y/6))
						val score=maxOf(pixel.red,pixel.green,pixel.blue)-minOf(pixel.red,pixel.green,pixel.blue)
						if(score>best && pixel.alpha>.8f) { best=score; color=pixel }
					}
					sample(color)
				}
			})
		}
	}
}

@Composable
private fun ResumeRing(item: DockResume, watching: Boolean) {
	val cs=MaterialTheme.colorScheme
	Box(Modifier.size(44.dp).background(cs.onSurface.copy(alpha=.09f),CircleShape),contentAlignment=Alignment.Center) {
		item.fraction?.let { value ->
			CircularProgressIndicator(progress={value},modifier=Modifier.fillMaxSize(),color=cs.primary,
				strokeWidth=2.5.dp,trackColor=cs.onSurface.copy(alpha=.12f),gapSize=0.dp)
		}
		Icon(painterResource(if(watching) R.drawable.ic_play else R.drawable.ic_book_page),
			"Continue",Modifier.size(21.dp),tint=cs.onSurface)
	}
}

@Composable
private fun ProgressLine(value: Float?) {
	if(value!=null) LinearProgressIndicator(progress={value},modifier=Modifier.fillMaxWidth().height(2.dp),
		trackColor=MaterialTheme.colorScheme.onSurface.copy(alpha=.14f),gapSize=0.dp,drawStopIndicator={})
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ResumeDeck(style: ContinueStyle, first: DockResume, floating: Boolean, hidden: Boolean,
	glass: Boolean, safeBottom: Dp, colors: FloatingNavBarColors, sharp: Boolean, watching: Boolean,
	open: (DockResume,Long?)->Unit, details:(DockResume)->Unit, tabs:@Composable ()->Unit,
	button:@Composable (FloatingNavBarColors)->Unit, originalDock: @Composable () -> Unit) {
	val cs=MaterialTheme.colorScheme
	val surface=Color(colors.container).copy(alpha=1f)
	val entries=remember(first) { listOf(first)+first.others }
	val pager=key(first.manga?.id,style) { rememberPagerState { entries.size } }
	val current=entries[pager.currentPage.coerceIn(entries.indices)]
	val tintById=remember(entries) { mutableStateMapOf<Long,Color>() }
	val tinted=style==ContinueStyle.TINTED || style==ContinueStyle.GRADIENT
	val split=style==ContinueStyle.SPLIT || style==ContinueStyle.DUAL
	val compact=style==ContinueStyle.COMPACT
	var expanded by remember(style,current.manga?.id) { mutableStateOf(false) }
	val tint by animateColorAsState(if(tinted && !hidden)
		(tintById[current.manga?.id] ?: cs.primary).copy(alpha=.34f) else Color.Transparent,label="Cover tint")
	val card: @Composable ()->Unit = {
		AnimatedVisibility(!hidden,enter=expandVertically(expandFrom=Alignment.Bottom)+fadeIn(),
			exit=shrinkVertically(shrinkTowards=Alignment.Bottom)+fadeOut()) {
			Column(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalAlignment=Alignment.CenterHorizontally) {
				HorizontalPager(pager,modifier=Modifier.fillMaxWidth().animateContentSize()) { page ->
					val item=entries[page]
					val read={ open(item,null) }
					val more={ details(item) }
					val pct=item.fraction?.let { "${(it*100).toInt()}%" }
					val inline=style==ContinueStyle.SLIM || compact
					Column(Modifier.fillMaxWidth()) {
						Row(Modifier.fillMaxWidth().heightIn(min=if(inline) 48.dp else 62.dp)
							.combinedClickable(onClick={if(compact) expanded=!expanded else read()},onLongClick=more)
							.padding(vertical=6.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),
							verticalAlignment=Alignment.CenterVertically) {
							ResumeArt(item,if(inline) 26.dp else if(tinted) 48.dp else 40.dp,inline || style==ContinueStyle.SPLIT,
								if(tinted) { value -> item.manga?.let { tintById[it.id]=value } } else null)
							Column(Modifier.weight(1f)) {
								if(tinted) Text(if(watching)"CONTINUE WATCHING" else "CONTINUE READING",
									fontSize=9.sp,lineHeight=13.sp,letterSpacing=.7.sp,color=cs.onSurfaceVariant,maxLines=1)
								Text(item.title,color=cs.onSurface,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Bold,
									fontSize=if(inline) 13.sp else 14.sp,lineHeight=18.sp)
								if(!inline) item.progress?.let { Text(it,fontSize=12.sp,lineHeight=17.sp,
									maxLines=1,overflow=TextOverflow.Ellipsis,color=cs.onSurfaceVariant) }
							}
							if(inline) {
								item.progress?.let { Text(it,Modifier.widthIn(max=84.dp),maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=11.sp,color=cs.onSurfaceVariant) }
								if(pct!=null) Text(pct,color=cs.onSurface,fontSize=11.sp,fontWeight=FontWeight.Bold)
								if(compact) Icon(painterResource(R.drawable.ic_expand_more),if(expanded)"Collapse" else "Expand",
									Modifier.size(20.dp).rotate(if(expanded)180f else 0f),tint=cs.onSurface)
								else Icon(painterResource(if(watching)R.drawable.ic_play else R.drawable.ic_book_page),"Continue",Modifier.size(18.dp),tint=cs.onSurface)
							} else if(!split) ResumeRing(item,watching)
						}
						if(inline || tinted) ProgressLine(item.fraction)
						AnimatedVisibility(compact && expanded) {
							Row(Modifier.fillMaxWidth().combinedClickable(onClick=read,onLongClick=more).padding(vertical=8.dp),
								verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
								ResumeArt(item,44.dp,false,null)
								Column(Modifier.weight(1f)) {
									Text(item.title,color=cs.onSurface,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelLarge)
									Row {
										TextButton({open(item,item.previous)},enabled=item.previous!=null){Text("Prev")}
										TextButton({open(item,item.next)},enabled=item.next!=null){Text("Next")}
									}
								}
								ResumeRing(item,watching)
							}
						}
					}
				}
				if(entries.size>1 && !compact && style!=ContinueStyle.SLIM) {
					Row(Modifier.padding(bottom=6.dp).semantics { contentDescription="Title ${pager.currentPage+1} of ${entries.size}" },
						horizontalArrangement=Arrangement.spacedBy(4.dp)) {
						repeat(entries.size) { index ->
							val selected=index==pager.currentPage
							Spacer(Modifier.size(if(selected) 12.dp else 4.dp,4.dp)
								.background(cs.onSurface.copy(alpha=if(selected) .9f else .28f),CircleShape))
						}
					}
				}
			}
		}
	}
	val action: @Composable ()->Unit = {
		Box(Modifier.size(70.dp).combinedClickable(onClick={open(current,null)},onLongClick={details(current)}),
			contentAlignment=Alignment.Center) { ResumeRing(current,watching) }
	}
	val clear=colors.copy(container=android.graphics.Color.TRANSPARENT)
	// Standalone cards own only their strip. Use exactly the same navigation
	// layout and glass as when Continue is disabled, including edge-to-edge.
	if (!style.integrated) {
		Column(Modifier.fillMaxWidth()) {
			AnimatedVisibility(!hidden, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
				Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
					horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
					Panel(Modifier.weight(1f), surface, glass, tint) { card() }
					if (split) Panel(Modifier.width(74.dp), surface, glass) { action() }
				}
			}
			originalDock()
		}
		return
	}
	if (sharp) {
		Box(Modifier.fillMaxWidth()) {
			DockGlass(glass, RectangleShape, Modifier.matchParentSize())
			Spacer(Modifier.matchParentSize().background(surface.copy(alpha = if (glass) .66f else 1f))
				.background(Brush.verticalGradient(listOf(tint, Color.Transparent))))
			Column(Modifier.fillMaxWidth().padding(bottom = safeBottom)) {
				HorizontalDivider(color = cs.onSurface.copy(alpha = .16f))
				if (split) Row(verticalAlignment = Alignment.CenterVertically) {
					Box(Modifier.weight(1f)) { card() }
					AnimatedVisibility(!hidden) { action() }
				} else card()
				if (!hidden && !tinted) HorizontalDivider(color = cs.onSurface.copy(alpha = .12f))
				tabs()
			}
		}
		return
	}
	Column(Modifier.fillMaxWidth().padding(start=14.dp,end=14.dp,bottom=safeBottom+8.dp,top=6.dp)) {
		when {
			style==ContinueStyle.DUAL && floating -> Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
				val density = LocalDensity.current
				var topHeight by remember { mutableStateOf(0.dp) }
				Panel(Modifier.weight(1f),surface,glass) {
					Column(Modifier.fillMaxWidth().onSizeChanged { size ->
						topHeight = with(density) { size.height.toDp() }
					}) {
						card()
						if(!hidden) HorizontalDivider(Modifier.padding(horizontal=14.dp),color=cs.onSurface.copy(alpha=.12f))
					}
					tabs()
				}
				Panel(Modifier.width(64.dp),surface,glass,pill=true) {
					Box(Modifier.fillMaxWidth().height(topHeight).clip(RectangleShape),contentAlignment=Alignment.Center) {
						if (topHeight > 0.dp) action()
						if (!hidden) HorizontalDivider(Modifier.width(24.dp).align(Alignment.BottomCenter),color=cs.onSurface.copy(alpha=.14f))
					}
					Box(Modifier.fillMaxWidth().height(70.dp),contentAlignment=Alignment.Center) { button(clear) }
				}
			}
			else -> Panel(Modifier.fillMaxWidth(),surface,glass,tint) {
				if(split) Row(verticalAlignment=Alignment.CenterVertically) {
					Box(Modifier.weight(1f)) { card() }
					AnimatedVisibility(!hidden) { action() }
				} else card()
				if(!hidden && !tinted) HorizontalDivider(Modifier.padding(horizontal=14.dp),color=cs.onSurface.copy(alpha=.12f))
				tabs()
			}
		}
	}
}
