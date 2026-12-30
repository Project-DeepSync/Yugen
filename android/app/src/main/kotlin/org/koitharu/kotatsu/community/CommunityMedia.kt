package org.koitharu.kotatsu.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.request.ImageRequest
import coil3.size.Size
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.combinedClickable
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R

private val mediaSuffix = Regex("""!\[GIF]\((/api/media/[a-zA-Z0-9_-]+|/api/message-media/dm_[a-zA-Z0-9_-]+|$GIF_LINK)\)$""")

internal fun attachmentUrl(context: Context, path: String) =
	if (path.startsWith("/api/media/")) CommunityPrefs.serverUrl(context) + path else path

/** Only render Community attachments and approved remote media paths. */
@Composable
internal fun CommunityText(text: String, maxLines: Int = Int.MAX_VALUE, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface, direct: Boolean = false, onHold: (() -> Unit)? = null) {
	val media = mediaSuffix.find(text)?.takeIf { direct || !it.groupValues[1].startsWith("/api/message-media/") }
	val raw = if (media == null) text else text.substring(0, media.range.first).trimEnd()
	val body = if (media?.groupValues?.get(1)?.startsWith("https://static.klipy.com/") == true)
		raw.replace(Regex("""(?m)^KLIPY (?:GIF|sticker)(?: · ([^\n]+))?\z"""), "$1").trimEnd()
	else raw
	if (body.isNotEmpty()) EmojiText(body, color, maxLines)
	if (media != null) CommunityImage(attachmentUrl(LocalContext.current, media.groupValues[1]), onHold = onHold)
}

private class UploadPrompt(val message: String, val canUpload: Boolean) {
	val answer = CompletableDeferred<Boolean>()
}

@Composable
internal fun rememberCommunityUpload(key: Any? = null, direct: Boolean = false): suspend (CommunityClient, Uri) -> String {
	val context = LocalContext.current
	val upload = rememberPreparedUpload(key, direct)
	return { api, uri -> upload(api) {
		context.contentResolver.openInputStream(uri)?.use(::prepareCommunityImage)
			?: throw CommunityError("Cannot open image.")
	} }
}

@Composable
internal fun rememberPreparedUpload(key: Any?, direct: Boolean = false): suspend (CommunityClient, () -> UploadImage) -> String {
	val context = LocalContext.current
	val prompt = remember(context, key) { mutableStateOf<UploadPrompt?>(null) }
	prompt.value?.let { dialog ->
		DisposableEffect(dialog) { onDispose { dialog.answer.cancel() } }
		AlertDialog(
			onDismissRequest = { dialog.answer.complete(false) },
			icon = { Icon(painterResource(R.drawable.ic_images), null) },
			title = { Text(if (dialog.canUpload) "Upload compressed image?" else "Image too large") },
			text = {
				Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
					Text(dialog.message)
					Text("Large images use more of our free hosting allowance. If you’d like to support Yugen, donations are always optional.",
						style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
				}
			},
			confirmButton = {
				TextButton(onClick = { dialog.answer.complete(dialog.canUpload) }) {
					Text(if (dialog.canUpload) "Upload" else "OK")
				}
			},
			dismissButton = { if (dialog.canUpload) TextButton(onClick = { dialog.answer.complete(false) }) { Text("Cancel") } },
		)
	}
	return remember(prompt, direct) {
		val upload: suspend (CommunityClient, () -> UploadImage) -> String = { api, prepare ->
			suspend fun confirm(dialog: UploadPrompt) {
				prompt.value = dialog
				try {
					if (!dialog.answer.await()) throw CancellationException("Upload cancelled")
				} finally {
					prompt.value = null
				}
			}
			val image = try {
				withContext(Dispatchers.IO) {
					prepare()
				}
			} catch (e: OversizedImage) {
				if (e.size >= 1_000_000) confirm(UploadPrompt(e.message.orEmpty(), false))
				throw e
			}
			if (image.needsConfirmation) {
				val original = "%.2f".format(image.originalSize / 1_000_000.0)
				val compressed = (image.bytes.size + 999) / 1000
				confirm(UploadPrompt("Yugen reduced this image from $original MB to $compressed KB on your phone. Your original stays unchanged.", true))
			}
			withContext(Dispatchers.IO) { api.uploadImage(image, direct) }
		}
		upload
	}
}

@Composable
internal fun rememberDraftMedia(key: Any? = null, direct: Boolean = false): DraftMedia {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val upload = rememberCommunityUpload(key, direct)
	return remember(context, scope, key, direct) { DraftMedia(context, scope, upload) }
}

internal class DraftMedia(private val context: Context, private val scope: CoroutineScope, private val upload: suspend (CommunityClient, Uri) -> String) {
	var uploading by mutableStateOf(false)
		private set
	var url by mutableStateOf("")
		private set
	private var credit by mutableStateOf("")
	fun clear() { url = ""; credit = "" }
	fun selectGif(gif: Gif) {
		if (!uploading && Regex(GIF_LINK).matches(gif.url)) {
			url = gif.url
			credit = gif.credit.substringAfter(" · ", "")
		}
	}

	// Replies and reviews use plain text bodies. Keep their attachment portable as a relative Markdown image.
	fun body(text: String) = if (url.isEmpty()) text else listOf(text.trim(), credit, "![GIF]($url)").filter { it.isNotEmpty() }.joinToString("\n")

	@OptIn(ExperimentalFoundationApi::class)
	fun receiver(): Modifier = Modifier.contentReceiver { content ->
		content.consume { item ->
			val uri = item.uri
			if (uri == null || uri.scheme != "content" || !content.clipEntry.clipData.description.hasMimeType("image/*")) false
			else {
				// Keep the IME permission grant alive while copying the transient content URI.
				attach(uri, content)
				true
			}
		}
	}

	fun attach(uri: Uri, grant: Any? = null, release: () -> Unit = {}) {
		if (uploading) {
			release()
			return
		}
		uploading = true
		scope.launch {
			try {
				val session = CommunityPrefs.loadSession(context) ?: error("Sign in to attach an image.")
				url = upload(CommunityClient(session.server, session.token), uri)
				credit = ""
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				Toast.makeText(context, e.message ?: "Image upload failed.", Toast.LENGTH_LONG).show()
			} finally {
				release()
				java.lang.ref.Reference.reachabilityFence(grant)
				uploading = false
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediaTools(media: DraftMedia, commentImages: Boolean = false, busy: Boolean = false, append: (String) -> Unit) {
	var showEmoji by remember { mutableStateOf(false) }
	var stickerMode by remember { mutableStateOf(false) }
	var showGifs by remember { mutableStateOf(false) }
	val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
		if (uri != null) media.attach(uri)
	}
	IconButton(onClick = { showEmoji = true }, enabled = !busy) { Icon(painterResource(R.drawable.ic_emoji_mood), "Emoji") }
	if (showGifs) CommunityGifPicker(initialStickers = stickerMode,
		close = { showGifs = false },
		files = { showGifs = false; picker.launch("image/gif") },
		select = { media.selectGif(it); showGifs = false },
	)
	IconButton(onClick = { stickerMode = false; showGifs = true }, enabled = !busy && !media.uploading) {
		Text("GIF", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
	}
	IconButton(onClick = { stickerMode = true; showGifs = true }, enabled = !busy && !media.uploading) {
		Icon(painterResource(R.drawable.ic_yugen_sticker), "Stickers")
	}
	if (commentImages) IconButton(onClick = { picker.launch("image/*") }, enabled = !busy && !media.uploading) {
		Icon(painterResource(R.drawable.ic_images), "Attach image")
	}
	if (media.uploading) CircularProgressIndicator(Modifier.size(20.dp))
	if (media.url.isNotEmpty()) {
		CommunityImage(attachmentUrl(LocalContext.current, media.url), Modifier.size(40.dp))
		IconButton(onClick = media::clear, enabled = !busy) { Icon(painterResource(R.drawable.ic_close), "Remove attachment") }
	}
	if (showEmoji) EmojiPicker(close = { showEmoji = false }) { append(it); showEmoji = false }
}

@Composable
internal fun CommunityImage(url: String, modifier: Modifier? = null, onHold: (() -> Unit)? = null) {
	val ctx = LocalContext.current
	val model: Any = if (url.startsWith("/api/message-media/")) {
		val revision by CommunityPrefs.sessionChanges.collectAsState()
		val bytes by produceState<ByteArray?>(null, url, revision) {
			value = null
			val session = CommunityPrefs.loadSession(ctx) ?: return@produceState
			try {
				value = withContext(Dispatchers.IO) { CommunityClient(session.server, session.token).messageImage(url) }
			} catch (e: CancellationException) { throw e }
			catch (_: Exception) { value = ByteArray(0) }
		}
		if (bytes == null) { CircularProgressIndicator(Modifier.size(24.dp)); return }
		if (bytes!!.isEmpty()) { Text("Image unavailable"); return }
		bytes!!
	} else remember(ctx, url) { communityModel(ctx, url) }
	var expanded by remember(url) { mutableStateOf(false) }
	// A small GIF can be only 112 px wide. Give published media a display size
	// in dp, independent of its encoded pixels. Drafts supply their own fixed size.
	var ratio by remember(url) { mutableFloatStateOf(1.5f) }
	Box(modifier ?: Modifier.fillMaxWidth(), contentAlignment = if (modifier == null) Alignment.CenterStart else Alignment.Center) {
		AsyncImage(
			model = model, contentDescription = "View full image", contentScale = ContentScale.Fit,
			onSuccess = { state ->
				val image = state.result.image
				if (image.width > 0 && image.height > 0) ratio = image.width.toFloat() / image.height
			},
			modifier = (if (modifier == null) Modifier.widthIn(max = 420.dp).heightIn(max = 300.dp).aspectRatio(ratio)
				else Modifier.fillMaxSize()).combinedClickable(onClick = { expanded = true }, onLongClick = onHold),
		)
		if (modifier == null && url.startsWith("https://static.klipy.com/")) {
			Text("KLIPY", Modifier.align(Alignment.BottomStart).padding(4.dp)
				.background(androidx.compose.ui.graphics.Color.Black.copy(alpha = .72f), androidx.compose.foundation.shape.RoundedCornerShape(5.dp))
				.padding(horizontal = 5.dp, vertical = 2.dp),
				style = MaterialTheme.typography.labelSmall, color = androidx.compose.ui.graphics.Color.White)
		}
	}
	if (!expanded) return
	Dialog(onDismissRequest = { expanded = false },
		properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
		Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding().clipToBounds()) {
			var zoom by remember { mutableFloatStateOf(1f) }
			var pan by remember { mutableStateOf(Offset.Zero) }
			val context = LocalContext.current
			val request = remember(context, model) { (if (model is ImageRequest) model.newBuilder() else ImageRequest.Builder(context).data(model)).size(Size.ORIGINAL).build() }
			AsyncImage(
				model = request, contentDescription = "Full image", contentScale = ContentScale.Fit,
				modifier = Modifier.fillMaxSize()
					.pointerInput(url) {
						detectTransformGestures { center, delta, scale, _ ->
							val next = (zoom * scale).coerceIn(1f, 6f)
							val focus = center - Offset(size.width / 2f, size.height / 2f)
							val moved = (pan - focus) * (next / zoom) + focus + delta
							val x = size.width * (next - 1f) / 2f
							val y = size.height * (next - 1f) / 2f
							pan = Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
							zoom = next
						}
					}
					.pointerInput(url) {
						detectTapGestures(onDoubleTap = { point ->
							zoom = if (zoom > 1f) 1f else 2.5f
							pan = (Offset(size.width / 2f, size.height / 2f) - point) * (zoom - 1f)
						})
					}
					.graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y },
			)
			FilledTonalIconButton(onClick = { expanded = false }, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
				Icon(painterResource(R.drawable.ic_close), "Close image")
			}
		}
	}
}

// Value-based Material text fields do not always advertise their contentReceiver to Android IMEs.
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun KeyboardMedia(media: DraftMedia, content: @Composable () -> Unit) {
	val interceptor = remember(media) {
		androidx.compose.ui.platform.PlatformTextInputInterceptor { request, next ->
			next.startInputMethod { info ->
				val connection = request.createInputConnection(info)
				info.contentMimeTypes = arrayOf("image/gif", "image/webp", "image/png", "image/jpeg")
				object : android.view.inputmethod.InputConnectionWrapper(connection, false) {
					override fun commitContent(
						inputContentInfo: android.view.inputmethod.InputContentInfo,
						flags: Int,
						opts: android.os.Bundle?,
					): Boolean {
						if (!inputContentInfo.description.hasMimeType("image/*") || inputContentInfo.contentUri.scheme != "content") {
							return super.commitContent(inputContentInfo, flags, opts)
						}
						val granted = flags and android.view.inputmethod.InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION != 0
						if (granted) {
							try { inputContentInfo.requestPermission() } catch (_: SecurityException) { return false }
						}
						media.attach(inputContentInfo.contentUri, inputContentInfo) {
							if (granted) inputContentInfo.releasePermission()
						}
						return true
					}
				}
			}
		}
	}
	androidx.compose.ui.platform.InterceptPlatformTextInput(interceptor, content)
}

internal fun communityModel(context: Context, url: String): Any =
	if (url.startsWith("https://static.klipy.com/")) ImageRequest.Builder(context).data(url)
		.memoryCachePolicy(coil3.request.CachePolicy.DISABLED)
		.diskCachePolicy(coil3.request.CachePolicy.DISABLED).build()
	else url
