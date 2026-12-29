package org.koitharu.kotatsu.community

import org.koitharu.kotatsu.community.KeyboardMedia
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.koitharu.kotatsu.BuildConfig
import org.koitharu.kotatsu.R
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import java.io.File
import java.io.FileOutputStream

enum class QuoteTemplate(val label: String) {
	CLASSIC("Classic"),
	EDITORIAL("Editorial"),
	PARCHMENT("Framed"),
	MIDNIGHT("Sidebar"),
	AURORA("Spotlight"),
	MINIMAL("Minimal"),
}

enum class QuoteBackdrop(val label: String, val startHex: Int, val endHex: Int, val textHex: Int, val mutedHex: Int) {
	COVER("Cover", 0xFF141821.toInt(), 0xFF1F2736.toInt(), 0xFFF8FAFC.toInt(), 0xFFCBD5E1.toInt()),
	PAPER("Paper", 0xFFF7F4EC.toInt(), 0xFFEDE6D6.toInt(), 0xFF1F1B16.toInt(), 0xFF6B6257.toInt()),
	INK("Ink", 0xFF12141A.toInt(), 0xFF1D2230.toInt(), 0xFFF3F4F6.toInt(), 0xFFA1A8B8.toInt()),
	SUNSET("Sunset", 0xFF3D1C2E.toInt(), 0xFF8C3B32.toInt(), 0xFFFFF5EE.toInt(), 0xFFE6C5B8.toInt()),
	OCEAN("Ocean", 0xFF0E2439.toInt(), 0xFF1D4E6E.toInt(), 0xFFF0F9FF.toInt(), 0xFFAED3E8.toInt()),
	FOREST("Forest", 0xFF132A1E.toInt(), 0xFF284B37.toInt(), 0xFFF2FBF5.toInt(), 0xFFB0D1BC.toInt()),
	ROSE("Rose", 0xFF3A1D2B.toInt(), 0xFF6D364D.toInt(), 0xFFFFF1F5.toInt(), 0xFFE6BAC9.toInt()),
	ROYAL("Royal", 0xFF1E1B3A.toInt(), 0xFF3A2D6B.toInt(), 0xFFF5F3FF.toInt(), 0xFFC4B5FD.toInt()),
}

data class QuoteCardDraft(
	val quotedText: String,
	val workTitle: String = "",
	val authorName: String = "",
	val chapterTitle: String = "",
	val coverUrl: String = "",
	val mediaType: CommunityMediaType = CommunityMediaType.NOVEL,
	val source: String = "",
	val workKey: String = "",
	val template: QuoteTemplate = QuoteTemplate.CLASSIC,
	val backdrop: QuoteBackdrop = QuoteBackdrop.COVER,
	val serifFont: Boolean = true,
	val italic: Boolean = false,
	val align: String = "LEFT",
	val signature: String = "",
	val spoiler: Boolean = false,
	val blurRadius: Float = 0f,
)

@Composable
fun QuoteCardPreview(
	draft: QuoteCardDraft,
	modifier: Modifier = Modifier,
) {
	val showCover = draft.backdrop == QuoteBackdrop.COVER && draft.coverUrl.isNotBlank()
	val bgColors = when {
		showCover -> listOf(Color(0xFF141821), Color(0xFF1F2736))
		else -> listOf(Color(draft.backdrop.startHex), Color(draft.backdrop.endHex))
	}
	val textColor = when {
		showCover -> Color(0xFFF8FAFC)
		else -> Color(draft.backdrop.textHex)
	}
	val mutedColor = when {
		showCover -> Color(0xFFCBD5E1)
		else -> Color(draft.backdrop.mutedHex)
	}
	val textAlign = when (draft.align) {
		"CENTER" -> TextAlign.Center
		"RIGHT" -> TextAlign.End
		else -> TextAlign.Start
	}
	val fontFamily = if (draft.serifFont) FontFamily.Serif else FontFamily.SansSerif
	val fontStyle = if (draft.italic) FontStyle.Italic else FontStyle.Normal

	Surface(
		modifier = modifier.fillMaxWidth(),
		shape = RoundedCornerShape(if (draft.template == QuoteTemplate.EDITORIAL) 8.dp else 22.dp),
		border = if (draft.template == QuoteTemplate.EDITORIAL || draft.template == QuoteTemplate.MINIMAL) {
			BorderStroke(1.dp, mutedColor.copy(alpha = 0.28f))
		} else null,
		shadowElevation = 4.dp,
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.background(Brush.linearGradient(bgColors)),
		) {
			if (showCover) {
				AsyncImage(
					model = draft.coverUrl,
					contentDescription = null,
					contentScale = ContentScale.Crop,
					modifier = Modifier
						.matchParentSize()
						.then(if (draft.blurRadius > 0f) Modifier.blur(draft.blurRadius.dp) else Modifier),
				)
				Box(
					modifier = Modifier
						.matchParentSize()
						.background(
							Brush.verticalGradient(
								listOf(Color.Black.copy(alpha = 0.52f), Color.Black.copy(alpha = 0.74f)),
							),
						),
				)
			}
			Column(
				modifier = Modifier.quoteLayout(draft.template, mutedColor).padding(if (draft.template == QuoteTemplate.MINIMAL) 12.dp else 18.dp),
				verticalArrangement = Arrangement.spacedBy(9.dp),
			) {
				Text(
					"“",
					fontFamily = FontFamily.Serif,
					fontSize = 40.sp,
					lineHeight = 32.sp,
					color = mutedColor.copy(alpha = .78f),
					modifier = Modifier.height(26.dp).align(when (draft.template) {
						QuoteTemplate.AURORA -> Alignment.CenterHorizontally
						QuoteTemplate.EDITORIAL -> Alignment.End
						else -> Alignment.Start
					}),
				)
				Text(
					text = draft.quotedText.trim().ifBlank { "Your quote goes here" },
					color = textColor,
					fontFamily = fontFamily,
					fontStyle = fontStyle,
					fontSize = 18.sp,
					lineHeight = 24.sp,
					textAlign = textAlign,
					modifier = Modifier.fillMaxWidth(),
				)
				when (draft.template) {
					QuoteTemplate.MINIMAL, QuoteTemplate.MIDNIGHT -> Unit
					QuoteTemplate.AURORA -> HorizontalDivider(Modifier.width(40.dp).align(Alignment.CenterHorizontally), color = mutedColor)
					QuoteTemplate.EDITORIAL -> HorizontalDivider(thickness = 2.dp, color = textColor)
					else -> HorizontalDivider(color = mutedColor.copy(alpha = 0.22f))
				}
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
					verticalAlignment = Alignment.Bottom,
				) {
					Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
						if (draft.workTitle.isNotBlank()) {
							Text(
								draft.workTitle,
								color = textColor,
								fontWeight = FontWeight.SemiBold,
								fontSize = 13.sp,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
						val meta = listOfNotNull(
							draft.chapterTitle.takeIf { it.isNotBlank() },
							draft.authorName.takeIf { it.isNotBlank() },
						).joinToString(" · ")
						if (meta.isNotBlank()) {
							Text(meta, color = mutedColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
						}
					}
					if (draft.signature.isNotBlank()) {
						Text(
							"— ${draft.signature}",
							color = mutedColor,
							fontSize = 12.sp,
							fontStyle = FontStyle.Italic,
						)
					}
				}
			}
		}
	}
}

@Composable
private fun StudioField(value: String, hint: String, modifier: Modifier = Modifier, multiline: Boolean = false, change: (String) -> Unit) {
	val c = MaterialTheme.colorScheme
	BasicTextField(
		value = value, onValueChange = change,
		modifier = modifier.fillMaxWidth().semantics { contentDescription = hint },
		textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onSurface),
		cursorBrush = SolidColor(c.primary), singleLine = !multiline,
		minLines = if (multiline) 2 else 1, maxLines = if (multiline) 5 else 1,
		decorationBox = { field ->
			Box(Modifier.background(c.onSurface.copy(alpha = .075f), RoundedCornerShape(16.dp))
				.padding(horizontal = 15.dp, vertical = 12.dp)) {
				if (value.isEmpty()) Text(hint, color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
				field()
			}
		},
	)
}

@Composable
private fun RowScope.StudioTool(label: String, active: Boolean, click: () -> Unit, content: @Composable () -> Unit) {
	val c = MaterialTheme.colorScheme
	Surface(
		modifier = Modifier.weight(1f).heightIn(min = 42.dp).semantics { contentDescription = label },
		selected = active, onClick = click, shape = CircleShape,
		color = if (active) c.primary.copy(alpha = .17f) else Color.Transparent,
		contentColor = if (active) c.primary else c.onSurfaceVariant,
	) { Box(contentAlignment = Alignment.Center) { content() } }
}

@Composable
private fun StudioTypography(draft: QuoteCardDraft, change: (QuoteCardDraft) -> Unit) {
	val c = MaterialTheme.colorScheme
	Row(Modifier.fillMaxWidth().background(c.onSurface.copy(alpha = .065f), CircleShape).padding(3.dp),
		verticalAlignment = Alignment.CenterVertically) {
		StudioTool("Serif", draft.serifFont, { change(draft.copy(serifFont = true)) }) {
			Text("Aa", fontFamily = FontFamily.Serif, fontSize = 18.sp)
		}
		StudioTool("Sans serif", !draft.serifFont, { change(draft.copy(serifFont = false)) }) {
			Text("Aa", fontFamily = FontFamily.SansSerif, fontSize = 17.sp)
		}
		StudioTool("Italic", draft.italic, { change(draft.copy(italic = !draft.italic)) }) {
			Text("I", fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, fontSize = 19.sp)
		}
		VerticalDivider(Modifier.height(18.dp), color = c.onSurface.copy(alpha = .2f))
		listOf("LEFT", "CENTER", "RIGHT").forEachIndexed { index, key ->
			StudioTool("Align ${key.lowercase()}", draft.align == key, { change(draft.copy(align = key)) }) {
				val tint = LocalContentColor.current
				androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
					repeat(4) { n ->
						val w = size.width * if (n % 2 == 0) 1f else .65f
						val x = (size.width - w) * index / 2f
						val y = size.height * (.125f + n * .25f)
						drawLine(tint, androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Offset(x + w, y), 1.6.dp.toPx())
					}
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteCardForgeSheet(
	initialDraft: QuoteCardDraft,
	onDismiss: () -> Unit,
	onSaved: (() -> Unit)? = null,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var draft by remember(initialDraft) { mutableStateOf(initialDraft) }
	var shareToFeed by remember { mutableStateOf(false) }
	var panel by remember { mutableIntStateOf(0) }
	var options by remember { mutableStateOf(false) }
	val editorList = rememberLazyListState()
	val cardLayer = rememberGraphicsLayer()
	val focus = androidx.compose.ui.platform.LocalFocusManager.current
	LaunchedEffect(options, shareToFeed) {
		if (options) {
			val last = if (panel == 0) 5 else 4
			editorList.animateScrollToItem(last)
		}
	}
	val captionMedia = rememberDraftMedia()
	var caption by remember { mutableStateOf("") }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf("") }
	val c = MaterialTheme.colorScheme

	LaunchedEffect(Unit) {
		val session = CommunityPrefs.loadSession(context)
		if (draft.signature.isBlank() && session != null) {
			draft = draft.copy(signature = session.name)
		}
	}

	ModalBottomSheet(
		onDismissRequest = onDismiss,
		dragHandle = null,
		containerColor = c.surface,
		sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
	) {
		Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp)) {
			Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
				Text("Quote Studio", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
				IconButton(onClick = onDismiss) { Icon(painterResource(R.drawable.ic_close), "Close", Modifier.size(20.dp)) }
			}
			LazyColumn(
				state = editorList,
				modifier = Modifier.weight(1f, fill = false),
				verticalArrangement = Arrangement.spacedBy(10.dp),
				contentPadding = PaddingValues(bottom = 10.dp),
			) {
				item { QuoteCardPreview(draft, Modifier.captureCard(cardLayer)) }
				item {
					Row(Modifier.fillMaxWidth().background(c.onSurface.copy(alpha = .065f), CircleShape).padding(3.dp)) {
						listOf("Text", "Style").forEachIndexed { i, title ->
							StudioTool(title, panel == i, { focus.clearFocus(); options = false; panel = i }) {
								Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
							}
						}
					}
				}
				if (panel == 0) {
					item { StudioField(draft.quotedText, "Write a quote…", multiline = true) { draft = draft.copy(quotedText = it) } }
					item { StudioTypography(draft) { draft = it } }
					item { StudioField(draft.signature, "Signature") { draft = draft.copy(signature = it) } }
				} else {
					item {
						LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							items(QuoteTemplate.entries.toList()) { tpl ->
								val selected = draft.template == tpl
								val sample = draft.backdrop
								Column(horizontalAlignment = Alignment.CenterHorizontally,
									modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable {
										draft = draft.copy(template = tpl)
									}) {
									Surface(shape = RoundedCornerShape(if (tpl == QuoteTemplate.EDITORIAL) 4.dp else 12.dp),
										border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c.primary else c.outlineVariant)) {
										Box(Modifier.size(78.dp, 48.dp).background(Brush.linearGradient(listOf(Color(sample.startHex), Color(sample.endHex)))),
											contentAlignment = Alignment.Center) {
											Text(when (tpl) {
												QuoteTemplate.CLASSIC -> "“Aa”"
												QuoteTemplate.EDITORIAL -> "Aa “"
												QuoteTemplate.AURORA -> "“Aa“"
												else -> "Aa"
											}, modifier = Modifier.fillMaxWidth().quoteLayout(tpl, Color(sample.textHex)), textAlign = TextAlign.Center, color = Color(sample.textHex),
												fontFamily = if (tpl == QuoteTemplate.MINIMAL) FontFamily.SansSerif else FontFamily.Serif, fontSize = 19.sp)
										}
									}
									Text(tpl.label, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall,
										color = if (selected) c.primary else c.onSurfaceVariant)
								}
							}
						}
					}
					item {
						Row(
							modifier = Modifier.horizontalScroll(rememberScrollState()),
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							QuoteBackdrop.entries.filter { it != QuoteBackdrop.COVER || draft.coverUrl.isNotBlank() }.forEach { bd ->
								val selected = draft.backdrop == bd
								Surface(
									modifier = Modifier
										.size(38.dp)
										.clip(CircleShape)
										.semantics { contentDescription = bd.label }
										.clickable {
											draft = draft.copy(backdrop = bd)
										},
									shape = CircleShape,
									border = BorderStroke(if (selected) 3.dp else 1.dp, if (selected) c.primary else c.outlineVariant),
								) {
									if (bd == QuoteBackdrop.COVER && draft.coverUrl.isNotBlank()) {
										AsyncImage(
											model = draft.coverUrl,
											contentDescription = "Cover",
											contentScale = ContentScale.Crop,
											modifier = Modifier.fillMaxSize(),
										)
									} else {
										Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(bd.startHex), Color(bd.endHex)))))
									}
								}
							}
						}
						if (draft.backdrop == QuoteBackdrop.COVER && draft.coverUrl.isNotBlank()) {
							Spacer(Modifier.height(8.dp))
							Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
								Text("Cover blur", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
								Slider(
									value = draft.blurRadius,
									onValueChange = { draft = draft.copy(blurRadius = it) },
									valueRange = 0f..25f,
									modifier = Modifier.weight(1f),
								)
							}
						}
					}

				}
				if (options) item {
					Column(Modifier.fillMaxWidth().background(c.onSurface.copy(alpha = .055f), RoundedCornerShape(20.dp)).padding(horizontal = 14.dp)) {
						Row(verticalAlignment = Alignment.CenterVertically) {
							Text("Also post to Community", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
							Switch(checked = shareToFeed, onCheckedChange = { shareToFeed = it })
						}
						Row(verticalAlignment = Alignment.CenterVertically) {
							Text("Mark as spoiler", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
							Switch(checked = draft.spoiler, onCheckedChange = { draft = draft.copy(spoiler = it) })
						}
						if (shareToFeed) {
							KeyboardMedia(captionMedia) {
								StudioField(caption, "Optional caption", Modifier.then(captionMedia.receiver())) { caption = it }
							}
							Row(verticalAlignment = Alignment.CenterVertically) { MediaTools(captionMedia) { caption += it } }
						}
					}
				}
			}
			if (error.isNotBlank()) Text(error, color = c.error, style = MaterialTheme.typography.bodySmall)
			Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
				modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
				Row(Modifier.weight(1f).clip(CircleShape).clickable { focus.clearFocus(); options = !options }.padding(vertical = 12.dp),
					verticalAlignment = Alignment.CenterVertically) {
					Text(if (shareToFeed) "Profile + Feed" else "Profile only", color = c.primary, style = MaterialTheme.typography.labelLarge,
						modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
					Icon(painterResource(R.drawable.ic_expand_more), "Sharing options", Modifier.size(20.dp).rotate(if (options) 0f else 180f), tint = c.primary)
				}
				FilledTonalIconButton(onClick = { scope.launch {
					focus.clearFocus()
					editorList.scrollToItem(0)
					withFrameNanos { }
					shareQuoteCardImage(context, cardLayer)
				} },
					enabled = draft.quotedText.isNotBlank()) {
					Icon(painterResource(R.drawable.ic_share), "Share image", Modifier.size(19.dp))
				}
				Button(
					onClick = {
						scope.launch {
							busy = true
							error = ""
							try {
								val session = CommunityPrefs.loadSession(context)
								if (session == null) {
									error = "Sign in in Settings → Community profile to save to your profile."
								} else {
									withContext(Dispatchers.IO) {
										CommunityClient(session.server, session.token).createQuoteCard(
											quotedText = draft.quotedText,
											workTitle = draft.workTitle,
											authorName = draft.authorName,
											chapterTitle = draft.chapterTitle,
											coverUrl = draft.coverUrl,
											mediaType = draft.mediaType,
											source = draft.source,
											workKey = draft.workKey,
											template = draft.template.name,
											backdrop = draft.backdrop.name,
										blurRadius = draft.blurRadius,
											fontFamily = if (draft.serifFont) "SERIF" else "SANS",
											textAlign = draft.align,
											italic = draft.italic,
											signature = draft.signature,
											spoiler = draft.spoiler,
											shareToFeed = shareToFeed,
											caption = captionMedia.body(caption),
										)
									}
									Toast.makeText(context, "Quote card saved!", Toast.LENGTH_SHORT).show()
									onSaved?.invoke()
									onDismiss()
								}
							} catch (e: Exception) {
								error = e.message ?: "Could not save quote card."
							} finally {
								busy = false
							}
						}
					},
					modifier = Modifier.heightIn(min = 44.dp),
					enabled = !busy && draft.quotedText.isNotBlank(),
				) {
					Text(if (busy) "Saving…" else if (shareToFeed) "Save & post" else "Save card")
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteCardGallerySheet(onDismiss: () -> Unit) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var quotes by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
	var loading by remember { mutableStateOf(true) }
	var error by remember { mutableStateOf("") }
	var refresh by remember { mutableIntStateOf(0) }

	LaunchedEffect(refresh) {
		loading = true
		error = ""
		try {
			val session = CommunityPrefs.loadSession(context)
			if (session == null) {
				error = "Sign in to view your saved quote cards."
			} else {
				quotes = withContext(Dispatchers.IO) { CommunityClient(session.server, session.token).getMyQuotes() }
			}
		} catch (e: Exception) {
			error = e.message ?: "Failed to load quote cards."
		} finally {
			loading = false
		}
	}

	ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
		Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
				Text("My Quote Cards", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
				IconButton(onClick = onDismiss) { Icon(painterResource(R.drawable.ic_close), "Close") }
			}
			if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
			if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
			LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
				items(quotes, key = { it.optLong("id") }) { item ->
					val draft = quoteDraftFromJson(item)
					val cardLayer = rememberGraphicsLayer()
					Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
						QuoteCardPreview(draft, Modifier.captureCard(cardLayer))
						Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
							TextButton(onClick = { scope.launch { shareQuoteCardImage(context, cardLayer) } }) { Text("Share PNG") }
							TextButton(onClick = {
								scope.launch {
									val session = CommunityPrefs.loadSession(context) ?: return@launch
									withContext(Dispatchers.IO) {
										CommunityClient(session.server, session.token).deleteQuoteCard(item.optLong("id"))
									}
									refresh++
								}
							}) { Text("Delete", color = MaterialTheme.colorScheme.error) }
						}
					}
				}
			}
		}
	}
}

fun quoteDraftFromJson(obj: JSONObject): QuoteCardDraft {
	val tpl = runCatching { QuoteTemplate.valueOf(obj.optString("template", "CLASSIC")) }.getOrDefault(QuoteTemplate.CLASSIC)
	val rawBackdrop = obj.optString("backdrop", "COVER")
	val bd = if (rawBackdrop == "AUTO") QuoteBackdrop.COVER else {
		runCatching { QuoteBackdrop.valueOf(rawBackdrop) }.getOrDefault(QuoteBackdrop.COVER)
	}
	return QuoteCardDraft(
		quotedText = obj.optString("quotedText", obj.optString("quoted_text")),
		workTitle = obj.optString("workTitle", obj.optString("work_title")),
		authorName = obj.optString("authorName"),
		chapterTitle = obj.optString("chapterTitle"),
		coverUrl = obj.optString("coverUrl"),
		source = obj.optString("source"),
		template = tpl,
		backdrop = bd,
		blurRadius = obj.optDouble("blurRadius", 0.0).toFloat().coerceIn(0f, 25f),
		serifFont = obj.optString("fontFamily", "SERIF") != "SANS",
		italic = obj.optBoolean("italic", false),
		align = obj.optString("textAlign", "LEFT"),
		signature = obj.optString("signature"),
		spoiler = obj.optBoolean("spoiler", false),
	)
}

private fun Modifier.captureCard(layer: GraphicsLayer) = drawWithContent {
	layer.record { this@drawWithContent.drawContent() }
	drawLayer(layer)
}

private suspend fun shareQuoteCardImage(context: Context, layer: GraphicsLayer) {
	try {
		val bitmap = layer.toImageBitmap().asAndroidBitmap()
		val file = withContext(Dispatchers.IO) {
			val dir = File(context.cacheDir, "quote_cards").apply { mkdirs() }
			File(dir, "yugen_quote_${System.currentTimeMillis()}.png").also { target ->
				FileOutputStream(target).use { out -> check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) }
			}
		}
		val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", file)
		val intent = Intent(Intent.ACTION_SEND).apply {
			type = "image/png"
			putExtra(Intent.EXTRA_STREAM, uri)
			addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
		}
		context.startActivity(Intent.createChooser(intent, "Share Quote Card"))
	} catch (e: kotlinx.coroutines.CancellationException) {
		throw e
	} catch (e: Exception) {
		Toast.makeText(context, "Could not share quote card", Toast.LENGTH_SHORT).show()
	}
}

private fun Modifier.quoteLayout(style: QuoteTemplate, ink: Color): Modifier = when (style) {
	QuoteTemplate.PARCHMENT -> padding(7.dp).border(1.dp, ink.copy(alpha = .5f), RoundedCornerShape(15.dp))
	QuoteTemplate.MIDNIGHT -> padding(start = 10.dp).drawBehind {
		drawRoundRect(ink, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height))
	}
	QuoteTemplate.AURORA -> padding(horizontal = 8.dp)
	else -> this
}
