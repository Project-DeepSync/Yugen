package org.koitharu.kotatsu.main.ui.nav

import kotlinx.coroutines.launch
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.ContinueStyle
import org.koitharu.kotatsu.core.prefs.DockStyle
import org.koitharu.kotatsu.core.prefs.NavItem
import org.koitharu.kotatsu.home.ui.model.HomeMode
import org.koitharu.kotatsu.home.ui.model.StreamingKind

data class DockResume(val title: String, val progress: String?, val fraction: Float? = null,
	val manga: org.koitharu.kotatsu.parsers.model.Manga? = null,
	val previous: Long? = null, val next: Long? = null, val others: List<DockResume> = emptyList())

private fun NavItem.slot() = FloatingNavBarItem(id, title, icon)

@Composable
internal fun Modifier.dockSurface(color: Color, shape: Shape, glass: Boolean): Modifier {
	val cs = MaterialTheme.colorScheme
	val rim = if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularNavigation) cs.outlineVariant
		else cs.primary.copy(alpha = if (glass) .20f else .14f)
	if (!glass) return background(color, shape).border(1.dp, rim, shape)
	val reflection = Brush.verticalGradient(listOf(color.copy(alpha = .025f), Color.Transparent))
	val edge = Brush.verticalGradient(listOf(cs.onSurface.copy(alpha = .20f), rim, cs.onSurface.copy(alpha = .10f)))
	return background(color, shape).background(reflection, shape).border(1.dp, edge, shape)
}

@Composable
private fun DockPane(
	modifier: Modifier, shape: Shape, colors: FloatingNavBarColors, localGlass: Boolean,
	content: @Composable BoxScope.() -> Unit,
) {
	val tint = Color(colors.container)
	Box(modifier.clip(shape)) {
		DockGlass(localGlass, shape, Modifier.matchParentSize())
		if (shape != RectangleShape) Spacer(Modifier.matchParentSize().dockSurface(tint, shape, tint.alpha < 1f))
		content()
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun YugenDock(
	style: DockStyle, source: List<FloatingNavBarItem>, selectedId: Int, community: Boolean,
	colors: FloatingNavBarColors, glass: Boolean, resume: DockResume?,
	mode: HomeMode = HomeMode.MANGA, streaming: StreamingKind = StreamingKind.ANIME,
	streamingDefault: StreamingKind? = null, onSelect: (Int) -> Unit,
	onMode: (HomeMode) -> Unit = {}, onStreaming: (StreamingKind) -> Unit = {},
	stripStyle: ContinueStyle = ContinueStyle.STANDARD,
	openItem: (DockResume, Long?) -> Unit = { _, _ -> }, itemDetails: (DockResume) -> Unit = {},
	hideStrip: Boolean = false, bottomPixels: Int = 0, onContinue: () -> Unit = {}, onDetails: () -> Unit = {},
) {
	val sharp = style == DockStyle.EDGE_SHARP
	val floating = style.floating
	// A single panel has five equal slots. Merged split has a separate action island.
	val centeredFan = floating && resume != null && stripStyle.integrated && stripStyle != ContinueStyle.DUAL
	val standalone = stripStyle.custom && !stripStyle.integrated && resume != null
	val sharedResume = resume.takeUnless { standalone }
	val edge = sharp || (style == DockStyle.EDGE && !floating)
	val ink = Color(colors.unselectedContent)
	val active = if (community) R.id.nav_community else selectedId
	val buttons = remember(source, style, floating) {
		// Preserve the configured order. Reserve a destination for Explore even in older saved layouts.
		val defaults = listOf(NavItem.HOME, NavItem.FAVORITES, NavItem.EXPLORE, NavItem.HISTORY).map { it.slot() }
		val base = (source + defaults).distinctBy { it.id }.filter { it.id != R.id.nav_community }.take(4).toMutableList()
		if (base.none { it.id == R.id.nav_explore }) base[3] = NavItem.EXPLORE.slot()
		if (!floating) base.add(2, NavItem.COMMUNITY.slot().copy(icon = R.drawable.ic_yugen_community))
		base
	}
	var fan by remember { mutableStateOf(false) }
	var chooseMode by remember { mutableStateOf(false) }
	val safeBottom = with(androidx.compose.ui.platform.LocalDensity.current) { bottomPixels.toDp() }
	val surface = Color(colors.container).copy(alpha = 1f)
	val backdrop = glass && android.os.Build.VERSION.SDK_INT >= 31
	val sharedVisible = edge || (sharedResume != null && !hideStrip)
	// When Continue leaves, frost only the rounded controls instead of the entire bottom inset.
	val localGlass = backdrop && !sharedVisible
	val sharedAlpha by animateFloatAsState(if (sharedVisible) 1f else 0f, label = "Continue backdrop")
	// Preserve the pill outline over the shared backdrop without another glass layer.
	val paneColors = if (!edge) colors.copy(
		container = surface.copy(alpha = if (backdrop) .60f - .36f * sharedAlpha else 1f).toArgb(),
	) else colors
	val base = if (backdrop) surface.copy(alpha = .66f) else surface
	val flat = stripStyle == ContinueStyle.FLAT && sharedResume != null
	val shade = Brush.verticalGradient(
		0f to if (flat || sharp) base else Color.Transparent,
		(if (sharedResume != null) .17f else .12f) to base,
		.72f to base,
		1f to if (sharp) base else surface,
	)
	val topInset by androidx.compose.animation.core.animateDpAsState(
		if (sharp || (flat && !hideStrip)) 0.dp else if (sharedResume != null && !hideStrip) 24.dp else 6.dp, label = "Continue inset",
	)
	val frame = Modifier.padding(bottom = if (edge) safeBottom else safeBottom + 8.dp,
		top = topInset)
	val floatingButton: @Composable (FloatingNavBarColors) -> Unit = { buttonColors ->
		ModeFanButton(postMode = community, onNewPost = { onSelect(R.id.nav_community) },
			onCommunity = { onSelect(R.id.nav_community) }, dockColors = buttonColors,
			fanGlass = backdrop, centered = centeredFan,
			embedded = stripStyle.integrated && resume != null,
			liveGlass = if (stripStyle.custom && resume != null) backdrop && !stripStyle.integrated else localGlass,
			mode = mode, streamingKind = streaming, streamingDefault = streamingDefault,
			continueEnabled = resume != null, fanOpen = fan, onFanOpenChange = { fan = it },
			onModeSelected = onMode, onStreamingSelected = onStreaming, onContinue = onContinue, onDetails = onDetails)
	}
	val tabs: @Composable () -> Unit = {
		Row(Modifier.fillMaxWidth().padding(horizontal = if (edge) 0.dp else 7.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
			// Transfer width within each pair so the Community action never drifts.
			val balanced = centeredFan && style == DockStyle.PILL
			val pairOffsets = if (balanced) listOf(0, 2).map { first ->
				val shift by animateFloatAsState(
					when (active) {
						buttons[first].id -> .52f
						buttons[first + 1].id -> -.52f
						else -> 0f
					}, tween(240), label = "Pill pair $first",
				)
				shift
			} else emptyList()
			buttons.forEachIndexed { index, item ->
				if (centeredFan && index == 2) {
					Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
						floatingButton(colors.copy(container = android.graphics.Color.TRANSPARENT))
					}
				}
				val current = active == item.id
				val expanded = current && style == DockStyle.PILL
				val weight = if (balanced) {
					1.52f + pairOffsets[index / 2] * (if (index % 2 == 0) 1f else -1f)
				} else animateFloatAsState(if (expanded) 1.95f else 1f, label = "Dock width").value
				val bg by animateColorAsState(if (current && floating) ink.copy(alpha = .17f) else Color.Transparent, label = "Selection")
				val tint by animateColorAsState(if (current) ink else ink.copy(alpha = .67f), label = "Dock ink")
				val post = community && item.id == R.id.nav_community
				val action = if (post) stringResource(R.string.post) else null
				val title = action ?: stringResource(item.titleRes)
				val interaction = remember(item.id) { MutableInteractionSource() }
				val pressed by interaction.collectIsPressedAsState()
				val timeout = LocalViewConfiguration.current.longPressTimeoutMillis.toInt()
				val hold by animateFloatAsState(
					if (pressed && !chooseMode) 1f else 0f,
					animationSpec = if (pressed && !chooseMode) tween((timeout - 90).coerceAtLeast(1), delayMillis = 90)
						else tween(110), label = "Tab hold",
				)
				Box(Modifier.weight(weight).height(if (edge) 64.dp else 56.dp), contentAlignment = Alignment.Center) {
					val tabIcon: @Composable (Float) -> Unit = { progress ->
						Column(horizontalAlignment = Alignment.CenterHorizontally) {
							Row(verticalAlignment = Alignment.CenterVertically) {
								BadgedBox(badge = { if (item.badgeCount > 0) Badge { Text(item.badgeCount.toString()) } }) {
									Crossfade(if (post) R.drawable.ic_add else item.icon, animationSpec = tween(160), label = "Dock icon") { icon ->
										NavIcon(icon, current, { tint }, Modifier.size(if (balanced) 24.dp else 27.dp).graphicsLayer {
											if (icon == R.drawable.ic_add) { scaleX = 1.42f; scaleY = 1.42f }
										}.drawWithContent {
											drawContent()
											if (progress > 0f) {
												val outset = when {
													edge -> 2.dp
													style == DockStyle.DOT || expanded -> 3.dp
													else -> 6.dp
												}.toPx()
												val radius = size.minDimension / 2 + outset
												drawArc(ink.copy(alpha = progress.coerceAtMost(.9f)), -90f, 360f * progress, false,
													center - androidx.compose.ui.geometry.Offset(radius, radius),
													androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
													style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(),
														cap = androidx.compose.ui.graphics.StrokeCap.Round))
											}
										})
									}
								}
								AnimatedVisibility(expanded) {
									Text(title, Modifier.padding(start = 5.dp, end = 3.dp), color = tint, maxLines = 1,
										overflow = TextOverflow.Ellipsis, fontSize = if (balanced) 11.sp else 12.sp, fontWeight = FontWeight.SemiBold)
								}
							}
							if (edge) androidx.compose.foundation.text.BasicText(
								title, Modifier.padding(top = 4.dp), maxLines = 1, softWrap = false,
								style = MaterialTheme.typography.labelMedium.copy(color = tint, letterSpacing = 0.sp, lineHeight = 15.sp),
								autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(8.sp, 12.sp, .25.sp),
							)
							if (style == DockStyle.DOT) Spacer(Modifier.padding(top = 5.dp).size(6.dp)
								.background(if (current) tint else Color.Transparent, CircleShape))
						}
					}
					if (item.id == R.id.nav_community) {
						ModeFanButton(
							postMode = post, onNewPost = { onSelect(item.id) }, onCommunity = { onSelect(item.id) },
							embedded = true, centered = true, fanGlass = backdrop, tabContent = tabIcon,
							dockColors = colors.copy(container = android.graphics.Color.TRANSPARENT),
							mode = mode, streamingKind = streaming, streamingDefault = streamingDefault,
							continueEnabled = false, fanOpen = fan, onFanOpenChange = { fan = it },
							onModeSelected = onMode, onStreamingSelected = onStreaming, onContinue = onContinue, onDetails = onDetails,
						)
					} else {
						Box(Modifier.then(if (style == DockStyle.SPLIT) Modifier.size(52.dp) else Modifier.fillMaxSize())
							.clip(CircleShape).background(bg).combinedClickable(interactionSource = interaction, indication = LocalIndication.current,
								role = if (post) Role.Button else Role.Tab, onClickLabel = action,
								onClick = { onSelect(item.id) }, onLongClickLabel = stringResource(R.string.ds_mode_switch),
								onLongClick = { chooseMode = true })
							.semantics { if (!post) selected = current; contentDescription = title }, contentAlignment = Alignment.Center) {
							tabIcon(hold)
						}
					}
				}
			}
		}
	}
	val originalDock: @Composable () -> Unit = {
		Box(Modifier.fillMaxWidth()) {
			if (sharedAlpha > 0f) {
				Box(Modifier.matchParentSize().graphicsLayer { alpha = sharedAlpha }) {
					if (backdrop && !(community && android.os.Build.VERSION.SDK_INT >= 33)) {
						if (sharp) DockGlass(true, RectangleShape, Modifier.matchParentSize())
						else DockFrost(if (flat) .01f else if (sharedResume == null) .36f else .18f)
					}
					Spacer(Modifier.matchParentSize().background(shade))
					if (sharp) HorizontalDivider(color = ink.copy(alpha = .16f))
				}
			}
			Column(Modifier.fillMaxWidth().then(if (edge || sharedResume != null) frame else Modifier.padding(top = 8.dp, bottom = safeBottom + 8.dp))) {
				if (sharedResume != null) AnimatedVisibility(
					visible = !hideStrip,
					enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
					exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
				) {
					Column {
						val cs = MaterialTheme.colorScheme
						val modeName = stringResource(when (mode) {
							HomeMode.MANGA -> R.string.ds_mode_manga
							HomeMode.NOVEL -> R.string.ds_mode_novel
							HomeMode.ANIME -> streaming.titleRes
						})
						val action: @Composable () -> Unit = {
							Icon(painterResource(if (mode == HomeMode.ANIME) R.drawable.ic_play else R.drawable.ic_book_page),
								stringResource(R.string._continue), Modifier.size(24.dp), tint = cs.primary)
						}
						val progressLine: @Composable () -> Unit = {
							sharedResume.fraction?.let { fraction ->
								LinearProgressIndicator(
									progress = { fraction },
									modifier = Modifier.fillMaxWidth().height(if (flat) 2.dp else 3.dp),
									color = cs.primary,
									trackColor = cs.onSurface.copy(alpha = .16f),
									gapSize = 0.dp,
									drawStopIndicator = {},
								)
							}
						}
						if (flat && !sharp) HorizontalDivider(color = cs.onSurface.copy(alpha = .12f))
						Row(Modifier.fillMaxWidth().combinedClickable(onClick = onContinue, onLongClick = onDetails)
							.padding(horizontal = if (flat) 16.dp else 22.dp, vertical = if (flat) 7.dp else 9.dp),
							verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
							if (flat) action()
							Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (flat) 0.dp else 3.dp)) {
								Text(sharedResume.title, color = cs.onSurface, fontSize = 16.sp, lineHeight = 21.sp,
									maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
								Text(listOfNotNull(modeName, sharedResume.progress?.takeIf { it.isNotBlank() }).joinToString("  ·  "),
									color = cs.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp,
									maxLines = 1, overflow = TextOverflow.Ellipsis)
								if (!flat) progressLine()
							}
							if (!flat) Box(Modifier.size(44.dp).background(cs.primary.copy(alpha = .14f), CircleShape),
								contentAlignment = Alignment.Center) { action() }
						}
						if (flat) progressLine()
						else if (edge) HorizontalDivider(Modifier.padding(horizontal = 22.dp), color = cs.onSurface.copy(alpha = .10f))
						if (!edge) Spacer(Modifier.height(if (flat) 8.dp else 4.dp))
					}
				}
				Row(Modifier.fillMaxWidth().padding(horizontal = if (edge) 0.dp else 16.dp),
					horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
					DockPane(Modifier.weight(1f), if (edge) RectangleShape else CircleShape, paneColors, localGlass) {
						tabs()
					}
					if (style.floating) {
						floatingButton(paneColors)
					}
				}
			}
		}
	}
	if (stripStyle.custom && resume != null) {
		ResumeDeck(stripStyle, resume, floating, hideStrip, backdrop, safeBottom, colors, sharp,
			mode == HomeMode.ANIME, openItem, itemDetails, tabs, floatingButton, originalDock)
	} else originalDock()
	if (chooseMode) ModePicker(mode, streaming, { chooseMode = false }, onMode, onStreaming)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModePicker(
	mode: HomeMode,
	streaming: StreamingKind,
	dismiss: () -> Unit,
	onMode: (HomeMode) -> Unit,
	onStreaming: (StreamingKind) -> Unit,
) {
	val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
	val scope = rememberCoroutineScope()
	val colors = MaterialTheme.colorScheme
	var closing by remember { mutableStateOf(false) }
	val options = listOf(
		Triple(R.string.ds_mode_manga, HomeMode.MANGA, null),
		Triple(R.string.ds_mode_novel, HomeMode.NOVEL, null),
		Triple(R.string.ds_mode_anime, HomeMode.ANIME, StreamingKind.ANIME),
		Triple(R.string.ds_mode_tv_movies, HomeMode.ANIME, StreamingKind.TV_MOVIES),
	)
	ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = colors.surfaceContainer) {
		Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp)) {
			Text(stringResource(R.string.ds_mode_switch), Modifier.padding(bottom = 6.dp),
				style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
			for (pair in options.chunked(2)) {
				Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
					for ((label, target, kind) in pair) {
						val active = mode == target && (kind == null || kind == streaming)
						Surface(
							modifier = Modifier.weight(1f).fillMaxHeight().semantics { selected = active },
							shape = RoundedCornerShape(20.dp),
							color = if (active) colors.primary else colors.surfaceContainerHighest,
							contentColor = if (active) colors.onPrimary else colors.onSurface,
							onClick = {
								if (!closing) scope.launch {
									closing = true
									try {
										sheet.hide()
										if (!sheet.isVisible) {
											dismiss()
											if (!active) {
												if (kind == null) onMode(target) else onStreaming(kind)
											}
										}
									} finally { closing = false }
								}
							},
						) {
							Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
								Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
									Icon(painterResource(modeIconRes(target, kind ?: StreamingKind.ANIME)), null, Modifier.size(26.dp))
									if (active) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp))
								}
								Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
							}
						}
					}
				}
			}
		}
	}
}

@Composable
internal fun BoxScope.DockFrost(fadeEnd: Float) {
	val mask = Brush.verticalGradient(0f to Color.Transparent, fadeEnd to Color.Black, 1f to Color.Black)
	DockGlass(true, RectangleShape, Modifier.matchParentSize().graphicsLayer {
		compositingStrategy = CompositingStrategy.Offscreen
	}.drawWithContent {
		drawContent()
		drawRect(mask, blendMode = BlendMode.DstIn)
	})
}
