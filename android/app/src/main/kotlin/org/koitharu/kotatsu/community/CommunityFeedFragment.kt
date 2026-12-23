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
import androidx.compose.ui.platform.LocalDensity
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityFeedScreen(
	settings: AppSettings,
	openComposerTick: Int = 0,
	bottomInsetPx: Int = 0,
	showStandaloneHeader: Boolean = false,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val c = MaterialTheme.colorScheme
	val density = LocalDensity.current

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

	var composerOpen by remember { mutableStateOf(false) }
	var draft by remember(mediaType) { mutableStateOf("") }
	var attachedImageUri by remember(mediaType) { mutableStateOf<Uri?>(null) }
	val postKey = remember(draft, mediaType) { java.util.UUID.randomUUID().toString() }
	val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
		if (uri != null) attachedImageUri = uri
	}

	LaunchedEffect(openComposerTick) {
		if (openComposerTick > 0) {
			session = CommunityPrefs.loadSession(context)
			composerOpen = true
		}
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

	if (composerOpen) {
		ModalBottomSheet(onDismissRequest = { composerOpen = false }) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.imePadding()
					.padding(horizontal = 20.dp)
					.padding(bottom = 24.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
					verticalAlignment = Alignment.CenterVertically,
				) {
					Text("New post · $modeTitle", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
					IconButton(onClick = { composerOpen = false }) {
						Icon(painterResource(R.drawable.ic_close), "Close")
					}
				}
				if (session == null) {
					Text(
						"Sign in via Settings → Community profile (GitHub or Email) to post.",
						color = c.onSurfaceVariant,
						style = MaterialTheme.typography.bodyMedium,
					)
				} else {
					TextField(
						value = draft,
						onValueChange = { draft = it },
						modifier = Modifier.fillMaxWidth(),
						enabled = !busy,
						minLines = 3,
						maxLines = 6,
						shape = RoundedCornerShape(18.dp),
						colors = TextFieldDefaults.colors(
							focusedContainerColor = c.primaryContainer.copy(alpha = 0.45f),
							unfocusedContainerColor = c.surfaceContainerHighest,
							focusedIndicatorColor = Color.Transparent,
							unfocusedIndicatorColor = Color.Transparent,
						),
						label = { Text("Share something with $modeTitle...") },
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.SpaceBetween,
						verticalAlignment = Alignment.CenterVertically,
					) {
						OutlinedButton(onClick = { imagePicker.launch("image/*") }, enabled = !busy) {
							Icon(painterResource(R.drawable.ic_save), null, modifier = Modifier.size(18.dp))
							Spacer(Modifier.width(8.dp))
							Text(if (attachedImageUri != null) "Image attached" else "Add image")
						}
						Button(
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
										composerOpen = false
										cursor = ""
										refresh++
									} catch (e: Exception) {
										error = e.message ?: "Failed to post."
									} finally {
										busy = false
									}
								}
							},
						) { Text("Post") }
					}
				}
			}
		}
	}

	val bottomDp = with(density) { bottomInsetPx.toDp() } + 88.dp

	Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
		Column(
			modifier = Modifier
				.fillMaxSize()
				.padding(horizontal = 16.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			Row(
				modifier = Modifier.fillMaxWidth().padding(top = if (showStandaloneHeader) 12.dp else 4.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				Column {
					Text(modeTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
					Text("Isolated feed for ${mediaType.name.lowercase()} mode", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
				}
				Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
					FilledTonalIconButton(onClick = { cursor = ""; refresh++ }) {
						Icon(painterResource(R.drawable.ic_sync), "Refresh")
					}
					if (showStandaloneHeader) {
						FilledIconButton(onClick = { composerOpen = true }) {
							Icon(painterResource(R.drawable.ic_add), "New post")
						}
					}
				}
			}

			if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
			if (error.isNotBlank()) Text(error, color = c.error, style = MaterialTheme.typography.bodySmall)

			LazyColumn(
				modifier = Modifier.weight(1f),
				verticalArrangement = Arrangement.spacedBy(10.dp),
				contentPadding = PaddingValues(bottom = bottomDp),
			) {
				if (entries.isEmpty() && !busy) {
					item {
						Surface(shape = RoundedCornerShape(20.dp), color = c.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
							Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
								Text("No posts in $modeTitle yet", style = MaterialTheme.typography.titleMedium)
								Text("Tap + at the top to share a post or quote card.", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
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
