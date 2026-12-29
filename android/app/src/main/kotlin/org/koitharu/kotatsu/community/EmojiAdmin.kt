package org.koitharu.kotatsu.community

import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.*
import org.koitharu.kotatsu.sync.backend.github.GithubApi
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import android.graphics.BitmapFactory
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import org.koitharu.kotatsu.R

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface EmojiAdminDependencies {
	val github: GithubApi
	val settings: org.koitharu.kotatsu.core.prefs.AppSettings
}

private fun ByteArray.isGif() = size >= 6 && take(3) == listOf(71.toByte(), 73.toByte(), 70.toByte())

private fun ByteArray.validEmojiGif(): Boolean {
	if (!isGif() || size > 256 * 1024) return false
	val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
	BitmapFactory.decodeByteArray(this, 0, size, info)
	return info.outMimeType == "image/gif" && info.outWidth in 1..256 && info.outHeight in 1..256
}

private fun Bitmap.emojiPng(): ByteArray {
	val side = minOf(width, height)
	val square = Bitmap.createBitmap(this, (width - side) / 2, (height - side) / 2, side, side)
	val output = ByteArrayOutputStream()
	check(Bitmap.createScaledBitmap(square, 128, 128, true).compress(Bitmap.CompressFormat.PNG, 100, output))
	return output.toByteArray().also { require(it.size <= 128 * 1024) }
}

private class PermissionIssue(message: String) : Exception(message)

private suspend fun Context.checkPublisher(api: GithubApi): String = withContext(Dispatchers.IO) {
	val token = CommunityPrefs.existingGithubToken(applicationContext)
		?: throw PermissionIssue("Connect GitHub in Cloud sync. Community sign-in alone doesn’t grant repository access.")
	val permissions = api.repo(token, EMOJI_REPO)?.permissions.orEmpty()
	if (permissions["push"] != true) throw PermissionIssue("This GitHub account needs write access to $EMOJI_REPO.")
	if (permissions["admin"] != true && communityRequest("users/me").str("role") != "admin") {
		throw PermissionIssue("Only repository or Community admins can publish directly.")
	}
	token
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdminEmojiButton(refresh: () -> Unit) {
	val ctx = LocalContext.current
	var open by remember { mutableStateOf(false) }
	val c = MaterialTheme.colorScheme
	Surface(onClick = { open = true }, modifier = Modifier.fillMaxWidth(),
		shape = RoundedCornerShape(18.dp), color = c.primary.copy(alpha = .08f)) {
		Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
			Icon(painterResource(R.drawable.ic_emoji_mood), null, tint = c.primary)
			Column(Modifier.weight(1f)) {
				Text("Upload emoji", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
				Text("Image or ZIP pack · Admins only", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
			}
			Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.onSurfaceVariant)
		}
	}
	if (!open) return
	val api = remember { EntryPointAccessors.fromApplication(ctx.applicationContext, EmojiAdminDependencies::class.java).github }
	val scope = rememberCoroutineScope()
	var authorized by remember { mutableStateOf(false) }
	var busy by remember { mutableStateOf(true) }
	var error by remember { mutableStateOf("") }
	var name by remember { mutableStateOf("") }
	var image by remember { mutableStateOf<ByteArray?>(null) }
	LaunchedEffect(Unit) {
		try {
			ctx.checkPublisher(api)
			authorized = true
		} catch (e: CancellationException) { throw e }
		catch (e: PermissionIssue) { error = e.message.orEmpty() }
		catch (_: Exception) { error = "Couldn’t check GitHub access. Reconnect GitHub or try again." }
		finally { busy = false }
	}
	var pack by remember { mutableStateOf<List<Pair<String, ByteArray>>>(emptyList()) }
	var bulk by remember { mutableStateOf(false) }
	var permitted by remember { mutableStateOf(false) }
	var progress by remember { mutableStateOf("") }
	val links = androidx.compose.ui.platform.LocalUriHandler.current
	val archive = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
		if (uri?.scheme == "content") scope.launch {
			busy = true
			error = ""
			pack = emptyList()
			bulk = false
			permitted = false
			name = ""
			image = null
			try {
				pack = withContext(Dispatchers.IO) {
					ZipInputStream(checkNotNull(ctx.contentResolver.openInputStream(uri)).buffered()).use { zip ->
						val result = mutableListOf<Pair<String,ByteArray>>()
						var total = 0
						var count = 0
						while (true) {
							ensureActive()
							val entry = zip.nextEntry ?: break
							require(++count <= 256)
							val bytes = ByteArrayOutputStream()
							val chunk = ByteArray(8192)
							while (true) {
								val n = zip.read(chunk)
								if (n < 0) break
								total += n
								require(total <= 16 * 1024 * 1024 && bytes.size() + n <= 2 * 1024 * 1024)
								bytes.write(chunk, 0, n)
							}
							val file = entry.name.substringAfterLast('/')
							if (file.startsWith('.') || file.substringAfterLast('.').lowercase() !in setOf("png", "gif")) continue
							val raw = bytes.toByteArray()
							val label = file.dropLast(4).lowercase().replace(Regex("[^a-z0-9_]+"), "_").take(32)
							val prepared = if (raw.isGif()) {
								if (!raw.validEmojiGif()) continue
								raw
							} else {
								val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
								BitmapFactory.decodeByteArray(raw, 0, raw.size, options)
								if (options.outMimeType != "image/png" || options.outWidth !in 1..1024 || options.outHeight !in 1..1024) continue
								val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: continue
								bitmap.emojiPng()
							}
							if (result.size >= 64) throw PermissionIssue("More than 64 compatible images. Split this ZIP into smaller packs.")
							result.add(label to prepared)
						}
						result
					}
				}
				bulk = pack.isNotEmpty()
				if (pack.isEmpty()) error = "Use PNG up to 1024 × 1024 or GIF up to 256 × 256 and 256 KiB."
			} catch (e: CancellationException) { throw e }
			catch (e: PermissionIssue) { error = e.message.orEmpty() }
			catch (_: Exception) { error = "Can’t read this ZIP. Use a smaller pack, up to 16 MiB unpacked." }
			finally { busy = false }
		}
	}
	val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
		if (uri?.scheme == "content") scope.launch {
			image = null
			bulk = false
			pack = emptyList()
			name = ""
			busy = true
			error = ""
			try {
				image = withContext(Dispatchers.IO) {
					ctx.contentResolver.openInputStream(uri)?.buffered()?.use { input ->
						input.mark(8)
						val gif = input.read() == 71 && input.read() == 73 && input.read() == 70
						if (gif) {
							input.reset()
							val bytes = ByteArrayOutputStream()
							val chunk = ByteArray(8192)
							while (true) {
								val n = input.read(chunk)
								if (n < 0) break
								if (bytes.size() + n > 256 * 1024) throw PermissionIssue("Choose a GIF up to 256 KiB.")
								bytes.write(chunk, 0, n)
							}
							val raw = bytes.toByteArray()
							if (!raw.validEmojiGif()) throw PermissionIssue("Choose a valid GIF up to 256 × 256.")
							return@withContext raw
						}
					}
					val req = ImageRequest.Builder(ctx).data(uri).size(256).allowHardware(false).build()
					val bitmap = checkNotNull(SingletonImageLoader.get(ctx).execute(req).image).toBitmap()
					bitmap.emojiPng()
				}
			} catch (e: CancellationException) { throw e }
			catch (e: PermissionIssue) { error = e.message.orEmpty() }
			catch (_: Exception) { error = "Couldn’t prepare this image. Choose another one." }
			finally { busy = false }
		}
	}
	val busyNow by rememberUpdatedState(busy)
	ModalBottomSheet(
		onDismissRequest = { if (!busy) open = false },
		sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden || !busyNow }),
		containerColor = c.surface,
		shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
	) {
		Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
			.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
			Row(verticalAlignment = Alignment.CenterVertically) {
				Text("Upload emoji", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
				IconButton({ open = false }, enabled = !busy) { Icon(painterResource(R.drawable.ic_close), "Close") }
			}
			if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
			if (authorized) {
				Row(Modifier.fillMaxWidth().background(c.primary.copy(alpha = .08f), RoundedCornerShape(22.dp)).padding(18.dp),
					verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
					val preview = if (bulk) pack.firstOrNull()?.second else image
					if (preview == null) Icon(painterResource(R.drawable.ic_emoji_mood), null, Modifier.size(56.dp), tint = c.primary)
					else AsyncImage(preview, "Emoji preview", Modifier.size(56.dp))
					Column(Modifier.weight(1f)) {
						Text(if (bulk) "${pack.size} emoji in batch" else if (name.isBlank()) "Emoji preview" else ":$name:", style = MaterialTheme.typography.titleMedium)
						Text("PNG or GIF · GIF up to 256 px / 256 KiB", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
					}
				}
				Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
					for (zip in listOf(false,true)) {
						Surface(onClick = {
							if (zip) archive.launch(arrayOf("application/zip","application/x-zip-compressed")) else picker.launch("image/*")
						}, enabled = !busy, modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp), color = c.onSurface.copy(alpha = .07f)) {
							Column(Modifier.padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
								Icon(painterResource(if (zip) R.drawable.ic_folder_file else R.drawable.ic_images), null, tint = c.primary)
								Text(if (zip) "Browse ZIP" else "Choose image", style = MaterialTheme.typography.labelLarge, color = c.onSurface)
							}
						}
					}
				}
				if (pack.isNotEmpty()) {
					Row(verticalAlignment = Alignment.CenterVertically) {
						Text("Publish all · up to 64 images", Modifier.weight(1f))
						Switch(bulk, { bulk = it }, enabled = !busy)
					}
					Text("Tap a preview to publish just one.", style = MaterialTheme.typography.bodySmall)
					Row(Modifier.horizontalScroll(rememberScrollState())) {
						for ((label, png) in pack) IconButton({ bulk = false; image = png; name = label }, enabled = !busy) {
							AsyncImage(png, label, Modifier.size(38.dp))
						}
					}
				}
				val fill = c.onSurface.copy(alpha = .06f)
				if (!bulk) TextField(name, { name = it.lowercase().filter { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '_' }.take(32) },
					modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
					colors = TextFieldDefaults.colors(focusedContainerColor = fill, unfocusedContainerColor = fill,
						focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent),
					label = { Text("Emoji name") }, supportingText = { Text("2–32 lowercase letters, numbers or underscores") }, singleLine = true, enabled = !busy)
				Text("Public on GitHub · $EMOJI_REPO/main. Only publish artwork you can redistribute. Emoji.gg Basic licenses forbid redistribution. Check each image and include any required credits before publishing.",
					style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
				TextButton({ runCatching { links.openUri("https://emoji.gg/licenses") }.onFailure { error = "Open emoji.gg/licenses in a browser." } }) {
					Text("Check emoji.gg licenses ↗")
				}
				if (bulk) Row(verticalAlignment = Alignment.CenterVertically) {
					Checkbox(permitted, { permitted = it }, enabled = !busy)
					Text("I have permission to redistribute every emoji in this batch.")
				}
			}
			if (error.isNotBlank()) Text(error, color = c.error)
			if (authorized) Button({
				val items = if (bulk) pack else listOf(name to (image ?: return@Button))
				busy = true
				error = ""
				scope.launch {
					try {
						val token = ctx.checkPublisher(api)
						val seen = mutableSetOf<String>()
						var added = 0
						for ((index, item) in items.withIndex()) {
							val (label, bytes) = item
							progress = "Checking ${index + 1} of ${items.size} · $added published"
							val ext = if (bytes.isGif()) "gif" else "png"
							val path = "$EMOJI_FOLDER/$label.$ext"
							if (label.length < 2 || !seen.add(label) ||
								listOf("png", "gif").any { api.currentSha(token, EMOJI_REPO, "main", "$EMOJI_FOLDER/$label.$it") != null }) {
								if (!bulk) throw PermissionIssue("This emoji already exists. Choose a different name.")
								continue
							}
							if (added > 0) delay(1100)
							api.put(token, EMOJI_REPO, "main", path, bytes, null, "Add Community emoji :$label:")
							added++
						}
						val summary = "$added published · ${items.size - added} skipped (duplicate or short name)"
						if (added > 0) {
							Toast.makeText(ctx, if (bulk) summary else "Published :$name: on GitHub.", Toast.LENGTH_LONG).show()
							open = false
							refresh()
						} else error = summary
					} catch (e: CancellationException) { throw e }
					catch (e: PermissionIssue) { error = e.message.orEmpty() }
					catch (_: Exception) { error = "$progress. Publication interrupted. Retry to skip existing names." }
					finally { progress = ""; busy = false }
				}
			}, enabled = !busy && (if (bulk) permitted && pack.isNotEmpty() else image != null && name.length >= 2), modifier = Modifier.fillMaxWidth().height(52.dp)) {
				Text(progress.ifEmpty { if (bulk) "Publish ${pack.size} emoji" else "Publish emoji" })
			}
		}
	}
}
