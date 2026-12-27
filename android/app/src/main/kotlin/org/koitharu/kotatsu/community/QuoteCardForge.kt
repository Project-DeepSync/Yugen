package org.koitharu.kotatsu.community

import org.koitharu.kotatsu.community.KeyboardMedia
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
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
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import java.net.URL
import java.io.File
import java.io.FileOutputStream

enum class QuoteTemplate(val label: String) {
	CLASSIC("Classic"),
	EDITORIAL("Editorial"),
	PARCHMENT("Parchment"),
	MIDNIGHT("Midnight"),
	AURORA("Aurora"),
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
		draft.template == QuoteTemplate.MIDNIGHT -> listOf(Color(0xFF0D1117), Color(0xFF1A2233))
		draft.template == QuoteTemplate.PARCHMENT -> listOf(Color(0xFFF6EFE0), Color(0xFFEBDDC3))
		draft.template == QuoteTemplate.AURORA -> listOf(Color(0xFF112031), Color(0xFF2B4C65))
		else -> listOf(Color(draft.backdrop.startHex), Color(draft.backdrop.endHex))
	}
	val textColor = when {
		showCover -> Color(0xFFF8FAFC)
		draft.template == QuoteTemplate.MIDNIGHT || draft.template == QuoteTemplate.AURORA -> Color(0xFFF8FAFC)
		draft.template == QuoteTemplate.PARCHMENT -> Color(0xFF231D15)
		else -> Color(draft.backdrop.textHex)
	}
	val mutedColor = when {
		showCover -> Color(0xFFCBD5E1)
		draft.template == QuoteTemplate.MIDNIGHT || draft.template == QuoteTemplate.AURORA -> Color(0xFFCBD5E1)
		draft.template == QuoteTemplate.PARCHMENT -> Color(0xFF6E604E)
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
				modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
				verticalArrangement = Arrangement.spacedBy(14.dp),
			) {
				if (draft.template == QuoteTemplate.CLASSIC || draft.template == QuoteTemplate.PARCHMENT) {
					Text(
						"“",
						fontFamily = FontFamily.Serif,
						fontSize = 40.sp,
						lineHeight = 32.sp,
						color = mutedColor.copy(alpha = 0.55f),
					)
				}
				Text(
					text = draft.quotedText.ifBlank { "Select or write a quote to preview your card." },
					color = textColor,
					fontFamily = fontFamily,
					fontStyle = fontStyle,
					fontSize = 18.sp,
					lineHeight = 27.sp,
					textAlign = textAlign,
					modifier = Modifier.fillMaxWidth(),
				)
				HorizontalDivider(color = mutedColor.copy(alpha = 0.22f))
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
	var shareToFeed by remember { mutableStateOf(true) }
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
		sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
	) {
		LazyColumn(
			modifier = Modifier
				.fillMaxWidth()
				.fillMaxHeight(0.9f)
				.imePadding()
				.padding(horizontal = 18.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
			contentPadding = PaddingValues(bottom = 24.dp),
		) {
			item {
				Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
					Text("Quote Card Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
					IconButton(onClick = onDismiss) { Icon(painterResource(R.drawable.ic_close), "Close") }
				}
			}

			item {
				QuoteCardPreview(draft = draft)
			}

			item {
				OutlinedTextField(
					value = draft.quotedText,
					onValueChange = { draft = draft.copy(quotedText = it) },
					label = { Text("Quote text") },
					modifier = Modifier.fillMaxWidth(),
					minLines = 2,
					maxLines = 6,
				)
			}

			item {
				Text("Template", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
				Row(
					modifier = Modifier.horizontalScroll(rememberScrollState()),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					QuoteTemplate.entries.forEach { tpl ->
						FilterChip(
							selected = draft.template == tpl,
							onClick = { draft = draft.copy(template = tpl) },
							label = { Text(tpl.label) },
						)
					}
				}
			}

			item {
				Text("Backdrop", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
				Row(
					modifier = Modifier.horizontalScroll(rememberScrollState()),
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					QuoteBackdrop.entries.forEach { bd ->
						val selected = draft.backdrop == bd
						Surface(
							modifier = Modifier
								.size(38.dp)
								.clip(CircleShape)
								.clickable { draft = draft.copy(backdrop = bd) },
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

			item {
				Text("Typography & Layout", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
				Row(
					modifier = Modifier.horizontalScroll(rememberScrollState()),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					FilterChip(selected = draft.serifFont, onClick = { draft = draft.copy(serifFont = true) }, label = { Text("Serif") })
					FilterChip(selected = !draft.serifFont, onClick = { draft = draft.copy(serifFont = false) }, label = { Text("Sans") })
					FilterChip(selected = draft.italic, onClick = { draft = draft.copy(italic = !draft.italic) }, label = { Text("Italic") })
					listOf("LEFT" to "Left", "CENTER" to "Center", "RIGHT" to "Right").forEach { (key, label) ->
						FilterChip(selected = draft.align == key, onClick = { draft = draft.copy(align = key) }, label = { Text(label) })
					}
				}
			}

			item {
				Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
					OutlinedTextField(
						value = draft.signature,
						onValueChange = { draft = draft.copy(signature = it) },
						label = { Text("Signature") },
						singleLine = true,
						modifier = Modifier.weight(1f),
					)
					Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
						Checkbox(checked = draft.spoiler, onCheckedChange = { draft = draft.copy(spoiler = it) })
						Text("Spoiler")
					}
				}
			}

			item {
				Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
					Switch(checked = shareToFeed, onCheckedChange = { shareToFeed = it })
					Spacer(Modifier.width(10.dp))
					Text("Also post to Community Feed", style = MaterialTheme.typography.bodyMedium)
				}
				if (shareToFeed) {
					Spacer(Modifier.height(6.dp))
					KeyboardMedia(captionMedia) {
						OutlinedTextField(
							value = caption,
							onValueChange = { caption = it },
							label = { Text("Optional caption") },
							singleLine = true,
							modifier = Modifier.fillMaxWidth().then(captionMedia.receiver()),
						)
					}
					Row(verticalAlignment = Alignment.CenterVertically) { MediaTools(captionMedia) { caption += it } }
				}
			}

			if (error.isNotBlank()) {
				item { Text(error, color = c.error, style = MaterialTheme.typography.bodySmall) }
			}

			item {
				Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
					OutlinedButton(
						onClick = { scope.launch { shareQuoteCardImage(context, draft) } },
						modifier = Modifier.weight(1f),
						enabled = draft.quotedText.isNotBlank(),
					) {
						Text("Share Image")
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
						modifier = Modifier.weight(1f),
						enabled = !busy && draft.quotedText.isNotBlank(),
					) {
						Text(if (busy) "Saving..." else "Save Card")
					}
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
					Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
						QuoteCardPreview(draft)
						Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
							TextButton(onClick = { scope.launch { shareQuoteCardImage(context, draft) } }) { Text("Share PNG") }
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
		quotedText = obj.optString("quotedText"),
		workTitle = obj.optString("workTitle"),
		authorName = obj.optString("authorName"),
		chapterTitle = obj.optString("chapterTitle"),
		coverUrl = obj.optString("coverUrl"),
		source = obj.optString("source"),
		template = tpl,
		backdrop = bd,
		serifFont = obj.optString("fontFamily", "SERIF") != "SANS",
		italic = obj.optBoolean("italic", false),
		align = obj.optString("textAlign", "LEFT"),
		signature = obj.optString("signature"),
		spoiler = obj.optBoolean("spoiler", false),
	)
}

suspend fun shareQuoteCardImage(context: Context, draft: QuoteCardDraft) {
	val width = 1080
	val height = 1350
	val coverBmp = if (draft.backdrop == QuoteBackdrop.COVER && draft.coverUrl.isNotBlank()) {
		withContext(Dispatchers.IO) {
			runCatching {
				URL(draft.coverUrl).openStream().use { BitmapFactory.decodeStream(it) }
			}.getOrNull()
		}
	} else null

	val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
	val canvas = Canvas(bitmap)

	val showCover = coverBmp != null
	val startColor = when {
		showCover -> 0xFF141821.toInt()
		draft.template == QuoteTemplate.MIDNIGHT -> 0xFF0D1117.toInt()
		draft.template == QuoteTemplate.PARCHMENT -> 0xFFF6EFE0.toInt()
		draft.template == QuoteTemplate.AURORA -> 0xFF112031.toInt()
		else -> draft.backdrop.startHex
	}
	val endColor = when {
		showCover -> 0xFF1F2736.toInt()
		draft.template == QuoteTemplate.MIDNIGHT -> 0xFF1A2233.toInt()
		draft.template == QuoteTemplate.PARCHMENT -> 0xFFEBDDC3.toInt()
		draft.template == QuoteTemplate.AURORA -> 0xFF2B4C65.toInt()
		else -> draft.backdrop.endHex
	}
	val textColor = when {
		showCover -> 0xFFF8FAFC.toInt()
		draft.template == QuoteTemplate.MIDNIGHT || draft.template == QuoteTemplate.AURORA -> 0xFFF8FAFC.toInt()
		draft.template == QuoteTemplate.PARCHMENT -> 0xFF231D15.toInt()
		else -> draft.backdrop.textHex
	}
	val mutedColor = when {
		showCover -> 0xFFCBD5E1.toInt()
		draft.template == QuoteTemplate.MIDNIGHT || draft.template == QuoteTemplate.AURORA -> 0xFFCBD5E1.toInt()
		draft.template == QuoteTemplate.PARCHMENT -> 0xFF6E604E.toInt()
		else -> draft.backdrop.mutedHex
	}

	if (coverBmp != null) {
		val sourceBmp = if (draft.blurRadius > 0.5f) fastBlur(coverBmp, draft.blurRadius.toInt().coerceIn(1, 25)) else coverBmp
		val scale = maxOf(width.toFloat() / sourceBmp.width, height.toFloat() / sourceBmp.height)
		val dw = sourceBmp.width * scale
		val dh = sourceBmp.height * scale
		val left = (width - dw) / 2f
		val top = (height - dh) / 2f
		canvas.drawBitmap(sourceBmp, Rect(0, 0, sourceBmp.width, sourceBmp.height), RectF(left, top, left + dw, top + dh), null)
		if (sourceBmp !== coverBmp) sourceBmp.recycle()
		coverBmp.recycle()
		val scrimPaint = Paint().apply {
			shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 0x85000000.toInt(), 0xBD000000.toInt(), Shader.TileMode.CLAMP)
		}
		canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
	} else {
		val bgPaint = Paint().apply {
			shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), startColor, endColor, Shader.TileMode.CLAMP)
		}
		canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
	}

	val baseFamily = if (draft.serifFont) Typeface.SERIF else Typeface.SANS_SERIF
	val typeface = Typeface.create(baseFamily, if (draft.italic) Typeface.ITALIC else Typeface.NORMAL)
	val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
		color = textColor
		textSize = 48f
		this.typeface = typeface
	}
	val align = when (draft.align) {
		"CENTER" -> Layout.Alignment.ALIGN_CENTER
		"RIGHT" -> Layout.Alignment.ALIGN_OPPOSITE
		else -> Layout.Alignment.ALIGN_NORMAL
	}
	val padding = 100
	val layout = StaticLayout.Builder.obtain(draft.quotedText, 0, draft.quotedText.length, quotePaint, width - padding * 2)
		.setAlignment(align)
		.setLineSpacing(12f, 1.15f)
		.build()
	canvas.save()
	canvas.translate(padding.toFloat(), 260f)
	layout.draw(canvas)
	canvas.restore()

	val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
		color = mutedColor
		textSize = 32f
		this.typeface = Typeface.SANS_SERIF
	}
	val footer = listOfNotNull(
		draft.workTitle.takeIf { it.isNotBlank() },
		draft.chapterTitle.takeIf { it.isNotBlank() },
		draft.signature.takeIf { it.isNotBlank() }?.let { "— $it" },
	).joinToString("  ·  ")
	canvas.drawText(footer, padding.toFloat(), (height - 120).toFloat(), metaPaint)

	val dir = File(context.cacheDir, "quote_cards").apply { mkdirs() }
	val file = File(dir, "yugen_quote_${System.currentTimeMillis()}.png")
	FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
	bitmap.recycle()

	val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", file)
	val intent = Intent(Intent.ACTION_SEND).apply {
		type = "image/png"
		putExtra(Intent.EXTRA_STREAM, uri)
		addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
	}
	context.startActivity(Intent.createChooser(intent, "Share Quote Card"))
}

private fun fastBlur(src: Bitmap, radius: Int): Bitmap {
	val down = Bitmap.createScaledBitmap(src, (src.width / 6).coerceAtLeast(16), (src.height / 6).coerceAtLeast(16), true)
	val w = down.width
	val h = down.height
	val pix = IntArray(w * h)
	down.getPixels(pix, 0, w, 0, 0, w, h)
	val r = (radius / 2).coerceIn(1, 10)
	val out = IntArray(w * h)
	repeat(2) {
		for (y in 0 until h) {
			for (x in 0 until w) {
				var a = 0; var red = 0; var g = 0; var b = 0; var count = 0
				for (dx in -r..r) {
					val nx = (x + dx).coerceIn(0, w - 1)
					val c = pix[y * w + nx]
					a += (c ushr 24) and 0xFF
					red += (c ushr 16) and 0xFF
					g += (c ushr 8) and 0xFF
					b += c and 0xFF
					count++
				}
				out[y * w + x] = ((a / count) shl 24) or ((red / count) shl 16) or ((g / count) shl 8) or (b / count)
			}
		}
		for (x in 0 until w) {
			for (y in 0 until h) {
				var a = 0; var red = 0; var g = 0; var b = 0; var count = 0
				for (dy in -r..r) {
					val ny = (y + dy).coerceIn(0, h - 1)
					val c = out[ny * w + x]
					a += (c ushr 24) and 0xFF
					red += (c ushr 16) and 0xFF
					g += (c ushr 8) and 0xFF
					b += c and 0xFF
					count++
				}
				pix[y * w + x] = ((a / count) shl 24) or ((red / count) shl 16) or ((g / count) shl 8) or (b / count)
			}
		}
	}
	down.setPixels(pix, 0, w, 0, 0, w, h)
	return down
}
