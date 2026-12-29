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

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface EmojiAdminDependencies {
	val github: GithubApi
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

@Composable
internal fun AdminEmojiButton(refresh: () -> Unit) {
	val ctx = LocalContext.current
	var open by remember { mutableStateOf(false) }
	FilledTonalButton({ open = true }) {
		Icon(androidx.compose.ui.res.painterResource(org.koitharu.kotatsu.R.drawable.ic_upload_file), null, Modifier.size(18.dp))
		Text("  Upload emoji")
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
	val archive = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
		if (uri?.scheme == "content") scope.launch {
			busy = true
			error = ""
			pack = emptyList()
			image = null
			try {
				pack = withContext(Dispatchers.IO) {
					ZipInputStream(checkNotNull(ctx.contentResolver.openInputStream(uri)).buffered()).use { zip ->
						val result = mutableListOf<Pair<String,ByteArray>>()
						var total = 0
						var count = 0
						while (result.size < 64) {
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
							if (!file.endsWith(".png", true) || file.startsWith('.')) continue
							val raw = bytes.toByteArray()
							val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
							BitmapFactory.decodeByteArray(raw, 0, raw.size, options)
							if (options.outMimeType != "image/png" || options.outWidth !in 1..1024 || options.outHeight !in 1..1024) continue
							val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: continue
							val label = file.dropLast(4).lowercase().replace(Regex("[^a-z0-9_]+"), "_").take(32)
							result.add(label to bitmap.emojiPng())
						}
						result
					}
				}
				if (pack.isEmpty()) error = "No compatible PNG images. Use PNG files up to 1024 × 1024."
			} catch (e: CancellationException) { throw e }
			catch (_: Exception) { error = "Can’t read this ZIP. Use a smaller pack, up to 16 MiB unpacked." }
			finally { busy = false }
		}
	}
	val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
		if (uri?.scheme == "content") scope.launch {
			image = null
			busy = true
			error = ""
			try {
				image = withContext(Dispatchers.IO) {
					val req = ImageRequest.Builder(ctx).data(uri).size(256).allowHardware(false).build()
					val bitmap = checkNotNull(SingletonImageLoader.get(ctx).execute(req).image).toBitmap()
					bitmap.emojiPng()
				}
			} catch (e: CancellationException) { throw e }
			catch (_: Exception) { error = "Couldn’t prepare this image. Choose another one." }
			finally { busy = false }
		}
	}
	AlertDialog(
		onDismissRequest = { if (!busy) open = false },
		title = { Text("Publish emoji") },
		text = {
			Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
				if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
				if (authorized) {
					Text("Publishes a public PNG directly to $EMOJI_REPO on main. Only use artwork you have permission to share.")
					Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						image?.let { AsyncImage(it, "Emoji preview", Modifier.size(64.dp)) }
						OutlinedButton({ picker.launch("image/*") }, enabled = !busy) { Text("Choose image") }
					}
					TextButton({ archive.launch(arrayOf("application/zip", "application/x-zip-compressed")) }, enabled = !busy) {
						Text("Browse ZIP pack")
					}
					if (pack.isNotEmpty()) {
						Text("Choose one of the first 64 PNGs. Only publish if redistribution is permitted.", style = MaterialTheme.typography.bodySmall)
						Row(Modifier.horizontalScroll(rememberScrollState())) {
							for ((label, png) in pack) IconButton({ image = png; name = label }, enabled = !busy) {
								AsyncImage(png, label, Modifier.size(38.dp))
							}
						}
					}
					OutlinedTextField(name, { name = it.lowercase().filter { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '_' }.take(32) },
						label = { Text("Emoji name") }, singleLine = true, enabled = !busy)
					if (name.isNotEmpty()) Text(":$name:")
				}
				if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
			}
		},
		confirmButton = {
			if (authorized) Button({
				val bytes = image ?: return@Button
				busy = true
				error = ""
				scope.launch {
					try {
						val token = ctx.checkPublisher(api)
						val path = "$EMOJI_FOLDER/$name.png"
						if (api.currentSha(token, EMOJI_REPO, "main", path) != null) {
							throw PermissionIssue("This emoji already exists. Choose a different name.")
						}
						api.put(token, EMOJI_REPO, "main", path, bytes, null, "Add Community emoji :$name:")
						Toast.makeText(ctx, "Published :$name: on GitHub.", Toast.LENGTH_SHORT).show()
						open = false
						refresh()
					} catch (e: CancellationException) { throw e }
					catch (e: PermissionIssue) { error = e.message.orEmpty() }
					catch (_: Exception) { error = "Couldn’t confirm publication. Check GitHub access and main branch rules." }
					finally { busy = false }
				}
			}, enabled = !busy && image != null && name.length >= 2) { Text("Publish") }
		},
		dismissButton = { TextButton({ open = false }, enabled = !busy) { Text("Close") } },
	)
}
