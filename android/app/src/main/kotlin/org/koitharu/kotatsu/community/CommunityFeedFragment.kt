package org.koitharu.kotatsu.community

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.settings.compose.DropSauceTheme
import javax.inject.Inject

@AndroidEntryPoint
class CommunityFeedFragment : Fragment() {

	@Inject
	lateinit var settings: AppSettings

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			DropSauceTheme {
				CommunityFeedScreen(settings)
			}
		}
	}
}

@Composable
private fun CommunityFeedScreen(settings: AppSettings) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val c = MaterialTheme.colorScheme

	var mediaType by remember { mutableStateOf(CommunityPrefs.activeMediaType(settings)) }
	LaunchedEffect(settings) {
		settings.observe(AppSettings.KEY_HOME_MODE, "streaming_kind").collect {
			mediaType = CommunityPrefs.activeMediaType(settings)
		}
	}

	var session by remember { mutableStateOf<CommunitySession?>(null) }
	var sessionLoaded by remember { mutableStateOf(false) }
	LaunchedEffect(Unit) {
		session = CommunityPrefs.loadSession(context)
		sessionLoaded = true
	}

	var busy by remember(mediaType) { mutableStateOf(false) }
	var error by remember(mediaType) { mutableStateOf("") }
	var refresh by remember(mediaType) { mutableIntStateOf(0) }
	var cursor by remember(mediaType) { mutableStateOf("") }
	var more by remember(mediaType) { mutableStateOf(false) }
	val entries = remember(mediaType) { mutableStateListOf<JSONObject>() }

	var draft by remember(mediaType) { mutableStateOf("") }
	var attachedImageUri by remember(mediaType) { mutableStateOf<Uri?>(null) }
	val postKey = remember(draft, mediaType) { java.util.UUID.randomUUID().toString() }
	val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
		if (uri != null) attachedImageUri = uri
	}

	suspend fun loadFeed(reset: Boolean) {
		busy = true
		error = ""
		try {
			val api = CommunityClient(CommunityPrefs.serverUrl(context), session?.token.orEmpty())
			val reqCursor = if (reset) "" else cursor
			val res = withContext(Dispatchers.IO) {
				api.getSocialFeed(cursor = reqCursor, mediaType = mediaType)
			}
			if (reset) entries.clear()
			val arr = res.optJSONArray("items") ?: JSONArray()
			for (i in 0 until arr.length()) {
				entries.add(arr.getJSONObject(i))
			}
			cursor = res.optString("nextCursor")
			more = cursor.isNotBlank()
		} catch (e: CancellationException) {
			throw e
		} catch (e: CommunityError) {
			error = e.message.orEmpty()
		} catch (_: Exception) {
			error = "Could not load ${mediaType.name.lowercase()} feed."
		} finally {
			busy = false
		}
	}

	LaunchedEffect(sessionLoaded, mediaType, refresh) {
		if (!sessionLoaded) return@LaunchedEffect
		loadFeed(reset = cursor.isBlank())
	}

	val modeTitle = when (mediaType) {
		CommunityMediaType.ANIME -> "Anime Feed"
		CommunityMediaType.MANGA -> "Manga Feed"
		CommunityMediaType.NOVEL -> "Novel Feed"
		CommunityMediaType.MOVIES -> "Movies & TV Feed"
	}

	Surface(modifier = Modifier.fillMaxSize(), color = c.background) {
		Column(
			modifier = Modifier
				.fillMaxSize()
				.statusBarsPadding()
				.padding(horizontal = 16.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			Row(
				modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Column {
					Text(modeTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
					Text("Community posts for ${mediaType.name.lowercase()} mode", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
				}
				FilledTonalIconButton(onClick = { cursor = ""; refresh++ }) {
					Icon(painterResource(R.drawable.ic_refresh), "Refresh")
				}
			}

			if (session != null) {
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
					IconButton(onClick = { imagePicker.launch("image/*") }, enabled = !busy) {
						Icon(painterResource(R.drawable.ic_save), "Attach image", tint = if (attachedImageUri != null) c.primary else c.onSurfaceVariant)
					}
					TextField(
						value = draft,
						onValueChange = { draft = it },
						modifier = Modifier.weight(1f),
						enabled = !busy,
						maxLines = 3,
						shape = RoundedCornerShape(22.dp),
						colors = TextFieldDefaults.colors(
							focusedContainerColor = c.primaryContainer.copy(alpha = 0.45f),
							unfocusedContainerColor = c.surfaceContainerHighest,
							focusedIndicatorColor = Color.Transparent,
							unfocusedIndicatorColor = Color.Transparent,
						),
						label = { Text("Post to $modeTitle") },
					)
					FilledIconButton(
						enabled = (draft.isNotBlank() || attachedImageUri != null) && !busy,
						onClick = {
							scope.launch {
								val s = session ?: return@launch
								busy = true
								error = ""
								try {
									withContext(Dispatchers.IO) {
										val api = CommunityClient(s.server, s.token)
										val uploadedUrl = attachedImageUri?.let { uri ->
											val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
											val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
											if (bytes != null && bytes.isNotEmpty()) api.uploadImage(bytes, mime) else null
										}
										api.postSocial(draft, imageUrl = uploadedUrl, postKey = postKey, mediaType = mediaType)
									}
									draft = ""
									attachedImageUri = null
									cursor = ""
									refresh++
								} catch (e: Exception) {
									error = e.message ?: "Failed to post."
								} finally {
									busy = false
								}
							}
						},
					) { Icon(painterResource(R.drawable.ic_arrow_up), "Post") }
				}
			} else {
				Surface(shape = RoundedCornerShape(16.dp), color = c.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
					Text(
						"Sign in via Settings → Community profile to post in $modeTitle.",
						modifier = Modifier.padding(12.dp),
						style = MaterialTheme.typography.bodySmall,
						color = c.onSurfaceVariant,
					)
				}
			}

			if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
			if (error.isNotBlank()) Text(error, color = c.error, style = MaterialTheme.typography.bodySmall)

			LazyColumn(
				modifier = Modifier.weight(1f),
				verticalArrangement = Arrangement.spacedBy(10.dp),
				contentPadding = PaddingValues(bottom = 100.dp),
			) {
				if (entries.isEmpty() && !busy) {
					item {
						Surface(shape = RoundedCornerShape(20.dp), color = c.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
							Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
								Text("No posts in $modeTitle yet", style = MaterialTheme.typography.titleMedium)
								Text("Be the first to share a post or quote card!", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
							}
						}
					}
				}
				items(entries, key = { it.optLong("id") }) { post ->
					SocialPostCard(
						post = post,
						onReact = { emoji ->
							scope.launch {
								val s = session ?: return@launch
								runCatching {
									withContext(Dispatchers.IO) {
										CommunityClient(s.server, s.token).reactSocialPost(post.optLong("id"), emoji)
									}
									cursor = ""
									refresh++
								}
							}
						},
					)
				}
				if (!busy && more) {
					item {
						TextButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) { Text("Load more") }
					}
				}
			}
		}
	}
}
