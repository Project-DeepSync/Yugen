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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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

	var replyPost by remember { mutableStateOf<JSONObject?>(null) }
	replyPost?.let { activePost ->
		SocialPostRepliesSheet(
			post = activePost,
			onDismiss = { replyPost = null },
			onReplyAdded = {
				val idx = entries.indexOfFirst { it.optLong("id") == activePost.optLong("id") }
				if (idx >= 0) {
					val copy = JSONObject(entries[idx].toString())
					copy.put("replyCount", copy.optInt("replyCount", 0) + 1)
					entries[idx] = copy
				}
			},
		)
	}

	val bottomDp = with(density) { bottomInsetPx.toDp() }

	Box(modifier = Modifier.fillMaxSize()) {
		androidx.compose.material3.pulltorefresh.PullToRefreshBox(
			isRefreshing = busy,
			onRefresh = { cursor = ""; refresh++ },
			modifier = Modifier.fillMaxSize(),
		) {
			LazyColumn(
				modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
				contentPadding = PaddingValues(top = 8.dp, bottom = bottomDp + 24.dp),
			) {
				if (error.isNotBlank()) {
					item { Text(error, color = c.error, style = MaterialTheme.typography.bodySmall) }
				}
				if (entries.isEmpty() && !busy) {
					item {
						Surface(shape = RoundedCornerShape(20.dp), color = c.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
							Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
								Text("No posts in $modeTitle yet", style = MaterialTheme.typography.titleMedium)
								Text("Tap Post in the bottom bar to share a post or quote card.", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
							}
						}
					}
				}
				items(entries, key = { it.optLong("id") }) { post ->
					SocialPostCard(
						post = post,
						onReact = { emoji ->
							val postId = post.optLong("id")
							val idx = entries.indexOfFirst { it.optLong("id") == postId }
							if (idx >= 0) {
								val copy = JSONObject(entries[idx].toString())
								val prevEmoji = copy.optString("myReaction")
								val arr = copy.optJSONArray("reactions") ?: JSONArray()
								val nextArr = JSONArray()
								var added = false
								for (i in 0 until arr.length()) {
									val r = arr.getJSONObject(i)
									val e = r.optString("emoji")
									var cnt = r.optInt("count", 0)
									var reacted = r.optBoolean("reacted", false)
									if (e == prevEmoji && prevEmoji != emoji) {
										cnt = (cnt - 1).coerceAtLeast(0)
										reacted = false
									}
									if (e == emoji) {
										if (prevEmoji != emoji) cnt++
										reacted = true
										added = true
									}
									if (cnt > 0) nextArr.put(JSONObject().put("emoji", e).put("count", cnt).put("reacted", reacted))
								}
								if (!added) nextArr.put(JSONObject().put("emoji", emoji).put("count", 1).put("reacted", true))
								copy.put("reactions", nextArr)
								copy.put("myReaction", emoji)
								entries[idx] = copy
							}
							scope.launch {
								val s = session ?: return@launch
								runCatching {
									withContext(Dispatchers.IO) {
										CommunityClient(s.server, s.token).reactSocialPost(postId, emoji)
									}
								}
							}
						},
						onVote = { newVote ->
							val postId = post.optLong("id")
							val idx = entries.indexOfFirst { it.optLong("id") == postId }
							if (idx >= 0) {
								val copy = JSONObject(entries[idx].toString())
								val oldVote = copy.optInt("myVote", 0)
								var likes = copy.optInt("likes", 0)
								var dislikes = copy.optInt("dislikes", 0)
								if (oldVote == 1) likes = (likes - 1).coerceAtLeast(0)
								if (oldVote == -1) dislikes = (dislikes - 1).coerceAtLeast(0)
								if (newVote == 1) likes++
								if (newVote == -1) dislikes++
								copy.put("likes", likes)
								copy.put("dislikes", dislikes)
								copy.put("myVote", newVote)
								entries[idx] = copy
							}
							scope.launch {
								val s = session ?: return@launch
								runCatching {
									withContext(Dispatchers.IO) {
										CommunityClient(s.server, s.token).voteSocialPost(postId, newVote)
									}
								}
							}
						},
						onReply = { replyPost = post },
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
