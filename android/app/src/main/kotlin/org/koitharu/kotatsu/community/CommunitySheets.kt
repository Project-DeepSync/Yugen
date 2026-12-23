package org.koitharu.kotatsu.community

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.R

private fun JSONArray.rows(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityDiscussionSheet(
	target: CommunityTarget?,
	initialTab: String = "Comments",
	onDismiss: () -> Unit,
	currentTimestampSec: Int? = null,
	passageBlockIndex: Int? = null,
	passageExcerpt: String = "",
	feedMediaType: CommunityMediaType? = null,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val c = MaterialTheme.colorScheme
	var activeTab by remember(initialTab) { mutableStateOf(if (initialTab == "Community") "Feed" else "Comments") }
	var session by remember { mutableStateOf<CommunitySession?>(null) }
	var sessionLoaded by remember { mutableStateOf(false) }

	LaunchedEffect(Unit) {
		session = CommunityPrefs.loadSession(context)
		sessionLoaded = true
	}

	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf("") }
	var refresh by remember { mutableIntStateOf(0) }

	var threadId by remember(target) { mutableLongStateOf(0L) }
	var workId by remember(target) { mutableLongStateOf(0L) }
	var total by remember(target) { mutableIntStateOf(0) }
	var page by remember(target, activeTab) { mutableIntStateOf(0) }
	var cursor by remember(target, activeTab) { mutableStateOf("") }
	var more by remember { mutableStateOf(false) }
	val entries = remember(target, activeTab) { mutableStateListOf<JSONObject>() }

	var draft by remember { mutableStateOf("") }
	var spoiler by remember { mutableStateOf(false) }
	var replyTo by remember { mutableStateOf<JSONObject?>(null) }
	var quoteForgeOpen by remember { mutableStateOf(false) }
	var attachedImageUri by remember { mutableStateOf<Uri?>(null) }
	val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
		if (uri != null) attachedImageUri = uri
	}

	var reviewRating by remember { mutableIntStateOf(5) }
	var reviewTitle by remember { mutableStateOf("") }
	var reviewBody by remember { mutableStateOf("") }

	val postKey = remember(draft, replyTo, activeTab) { java.util.UUID.randomUUID().toString() }

	suspend fun attempt(block: suspend () -> Unit) {
		busy = true
		error = ""
		try {
			block()
		} catch (e: CancellationException) {
			throw e
		} catch (e: CommunityError) {
			error = e.message.orEmpty()
		} catch (_: Exception) {
			error = "Could not reach the Yugen community server. Check your connection or server URL."
		} finally {
			busy = false
		}
	}

	LaunchedEffect(sessionLoaded, session, target, activeTab, refresh) {
		if (!sessionLoaded) return@LaunchedEffect
		val server = CommunityPrefs.serverUrl(context)
		val api = CommunityClient(server, session?.token.orEmpty())
		attempt {
			if (page == 0 && cursor.isBlank()) {
				entries.clear()
				more = false
			}
			if (activeTab == "Feed") {
				val res = withContext(Dispatchers.IO) { api.getSocialFeed(cursor = cursor, mediaType = feedMediaType ?: target?.mediaType) }
				entries.addAll(res.optJSONArray("items")?.rows().orEmpty())
				cursor = res.optString("nextCursor")
				more = cursor.isNotBlank()
			} else if (target != null) {
				if (threadId == 0L) {
					val resolved = withContext(Dispatchers.IO) {
						api.resolveThread(target, includeComments = activeTab == "Comments" && passageBlockIndex == null)
					}
					threadId = resolved.optLong("threadId")
					workId = resolved.optLong("workId")
					val embeddedComments = resolved.optJSONObject("comments")
					if (activeTab == "Comments" && passageBlockIndex == null && embeddedComments != null) {
						total = embeddedComments.optInt("totalElements")
						entries.addAll(embeddedComments.optJSONArray("content")?.rows().orEmpty())
						more = entries.size < total
						return@attempt
					}
				}
				if (activeTab == "Comments" && threadId > 0L) {
					if (passageBlockIndex != null) {
						val res = withContext(Dispatchers.IO) { api.getPassageComments(threadId, passageBlockIndex) }
						val arr = res.optJSONArray("content")?.rows().orEmpty()
						total = arr.size
						entries.addAll(arr)
						more = false
					} else {
						val res = withContext(Dispatchers.IO) { api.getComments(threadId, page = page) }
						total = res.optInt("totalElements")
						entries.addAll(res.optJSONArray("content")?.rows().orEmpty())
						more = entries.size < total
					}
				} else if (activeTab == "Reviews" && workId > 0L) {
					val res = withContext(Dispatchers.IO) { api.getReviews(workId) }
					entries.addAll(res.optJSONArray("items")?.rows().orEmpty())
					more = false
				}
			}
		}
	}

	if (quoteForgeOpen && target != null) {
		QuoteCardForgeSheet(
			initialDraft = QuoteCardDraft(
				quotedText = "",
				workTitle = target.workTitle,
				chapterTitle = target.chapterTitle,
				coverUrl = target.coverUrl,
				mediaType = target.mediaType,
				source = target.source,
				workKey = target.workKey,
			),
			onDismiss = { quoteForgeOpen = false },
			onSaved = { page = 0; cursor = ""; refresh++ },
		)
	}

	ModalBottomSheet(
		onDismissRequest = onDismiss,
		sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.fillMaxHeight(0.88f)
				.imePadding()
				.padding(horizontal = 18.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
				Surface(shape = CircleShape, color = c.primaryContainer) {
					Icon(painterResource(R.drawable.ic_novel_comments), null, Modifier.padding(12.dp).size(22.dp), tint = c.onPrimaryContainer)
				}
				Column(Modifier.weight(1f)) {
					val title = when {
						activeTab == "Feed" -> "Community Feed"
						activeTab == "Reviews" -> "Reviews"
						passageBlockIndex != null -> if (total > 0) "Paragraph · $total" else "Paragraph Comments"
						total > 0 -> "Comments · $total"
						else -> "Comments"
					}
					Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
					if (target != null && activeTab != "Feed") {
						Text("${target.mediaType.name.lowercase().replaceFirstChar { it.uppercase() }} · ${target.chapterTitle}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1)
					}
				}
				if (passageExcerpt.isNotBlank() && activeTab == "Comments") {
				Surface(
					shape = RoundedCornerShape(14.dp),
					color = c.surfaceContainerHigh,
					modifier = Modifier.fillMaxWidth(),
				) {
					Text(
						"“$passageExcerpt”",
						style = MaterialTheme.typography.bodySmall,
						color = c.onSurfaceVariant,
						maxLines = 3,
						modifier = Modifier.padding(12.dp),
					)
				}
			}

			if (target != null && passageBlockIndex == null) {
					FilledTonalIconButton(onClick = { quoteForgeOpen = true }) {
						Icon(painterResource(R.drawable.ic_edit), "Create quote card")
					}
				}
				FilledTonalIconButton(onClick = onDismiss) {
					Icon(painterResource(R.drawable.ic_close), "Close")
				}
			}

			if (passageExcerpt.isNotBlank() && activeTab == "Comments") {
				Surface(
					shape = RoundedCornerShape(14.dp),
					color = c.surfaceContainerHigh,
					modifier = Modifier.fillMaxWidth(),
				) {
					Text(
						"“$passageExcerpt”",
						style = MaterialTheme.typography.bodySmall,
						color = c.onSurfaceVariant,
						maxLines = 3,
						modifier = Modifier.padding(12.dp),
					)
				}
			}

			if (target != null && passageBlockIndex == null) {
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					listOf("Comments", "Feed", "Reviews").forEach { tab ->
						FilterChip(
							selected = activeTab == tab,
							onClick = {
								activeTab = tab
								page = 0
								cursor = ""
								replyTo = null
							},
							label = { Text(tab) },
						)
					}
				}
			}

			if (busy || !sessionLoaded) LinearProgressIndicator(Modifier.fillMaxWidth())

			if (error.isNotBlank() && entries.isEmpty()) {
				Column(
					Modifier.fillMaxWidth().weight(1f).padding(24.dp),
					horizontalAlignment = Alignment.CenterHorizontally,
					verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
				) {
					Icon(painterResource(R.drawable.ic_novel_comments), null, Modifier.size(52.dp), tint = c.primary)
					Text("Discussion unavailable", style = MaterialTheme.typography.titleMedium)
					Text(error, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
					FilledTonalButton(onClick = { page = 0; cursor = ""; refresh++ }) { Text("Try again") }
				}
			} else {
				if (error.isNotBlank()) Text(error, color = c.error, style = MaterialTheme.typography.bodySmall)
				LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
					if (entries.isEmpty() && !busy) {
						item {
							Surface(shape = RoundedCornerShape(20.dp), color = c.surfaceContainerHigh) {
								Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
									Text(
										when (activeTab) {
											"Feed" -> "No community posts yet"
											"Reviews" -> "No reviews yet"
											else -> "Start the discussion"
										},
										style = MaterialTheme.typography.titleMedium,
									)
									Text("Be the first to share your thoughts!", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
								}
							}
						}
					}

					items(entries) { entry ->
						when (activeTab) {
							"Comments" -> CommentCard(
								comment = entry,
								onReply = { replyTo = entry },
								onVote = { valDelta ->
									scope.launch {
										val s = session ?: return@launch
										attempt {
											withContext(Dispatchers.IO) {
												CommunityClient(s.server, s.token).voteComment(entry.optLong("id"), valDelta)
											}
											page = 0; refresh++
										}
									}
								},
								onReact = { emoji ->
									scope.launch {
										val s = session ?: return@launch
										attempt {
											withContext(Dispatchers.IO) {
												CommunityClient(s.server, s.token).reactComment(entry.optLong("id"), emoji)
											}
											page = 0; refresh++
										}
									}
								},
							)
							"Feed" -> SocialPostCard(
								post = entry,
								onReact = { emoji ->
									scope.launch {
										val s = session ?: return@launch
										runCatching {
											withContext(Dispatchers.IO) {
												CommunityClient(s.server, s.token).reactSocialPost(entry.optLong("id"), emoji)
											}
											cursor = ""; refresh++
										}
									}
								},
							)
							"Reviews" -> ReviewCard(entry)
						}
					}

					if (!busy && more) {
						item {
							TextButton(onClick = { page++; refresh++ }, modifier = Modifier.fillMaxWidth()) {
								Text("Load more")
							}
						}
					}
				}

				if (session == null) {
					Surface(shape = RoundedCornerShape(16.dp), color = c.surfaceContainerHigh) {
						Text(
							"Sign in via Settings → Community profile (GitHub or Email) to post.",
							modifier = Modifier.fillMaxWidth().padding(12.dp),
							style = MaterialTheme.typography.bodySmall,
							color = c.onSurfaceVariant,
							textAlign = TextAlign.Center,
						)
					}
				} else if (activeTab == "Reviews") {
					Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 12.dp)) {
						Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
							Text("Rating:", style = MaterialTheme.typography.labelLarge)
							(1..5).forEach { star ->
								FilterChip(selected = reviewRating == star, onClick = { reviewRating = star }, label = { Text("$star★") })
							}
						}
						Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
							TextField(
								value = reviewBody,
								onValueChange = { reviewBody = it },
								modifier = Modifier.weight(1f),
								label = { Text("Write a review") },
								shape = RoundedCornerShape(24.dp),
								colors = communitySheetFieldColors(),
								maxLines = 3,
							)
							FilledIconButton(
								enabled = reviewBody.isNotBlank() && !busy && workId > 0L,
								onClick = {
									scope.launch {
										val s = session ?: return@launch
										attempt {
											withContext(Dispatchers.IO) {
												CommunityClient(s.server, s.token).submitReview(workId, reviewRating, reviewTitle, reviewBody)
											}
											reviewBody = ""
											refresh++
										}
									}
								},
							) { Icon(painterResource(R.drawable.ic_arrow_up), "Submit review") }
						}
					}
				} else {
					Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 12.dp)) {
						replyTo?.let { parent ->
							Row(verticalAlignment = Alignment.CenterVertically) {
								Text("Replying to ${parent.optString("pseudo", "Reader")}", style = MaterialTheme.typography.labelSmall, color = c.primary, modifier = Modifier.weight(1f))
								TextButton(onClick = { replyTo = null }) { Text("Cancel") }
							}
						}
						Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
							IconButton(onClick = { imagePicker.launch("image/*") }, enabled = !busy) {
								Icon(painterResource(R.drawable.ic_save), "Attach image", tint = if (attachedImageUri != null) c.primary else c.onSurfaceVariant)
							}
							TextField(
								value = draft,
								onValueChange = { draft = it },
								modifier = Modifier.weight(1f),
								enabled = !busy,
								maxLines = 4,
								shape = RoundedCornerShape(24.dp),
								colors = communitySheetFieldColors(),
								label = { Text(if (activeTab == "Feed") "Share with community" else "Add a comment") },
							)
							FilledIconButton(
								enabled = (draft.isNotBlank() || attachedImageUri != null) && !busy && (activeTab == "Feed" || threadId > 0L),
								onClick = {
									scope.launch {
										val s = session ?: return@launch
										attempt {
											withContext(Dispatchers.IO) {
												val api = CommunityClient(s.server, s.token)
												val uploadedUrl = attachedImageUri?.let { uri ->
													val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
													val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
													if (bytes != null && bytes.isNotEmpty()) api.uploadImage(bytes, mime) else null
												}
												if (activeTab == "Feed") {
													api.postSocial(
														draft,
														spoiler = spoiler,
														imageUrl = uploadedUrl,
														postKey = postKey,
														mediaType = feedMediaType ?: target?.mediaType ?: CommunityMediaType.NOVEL,
													)
												} else if (passageBlockIndex != null && uploadedUrl == null) {
													api.postPassageComment(threadId, passageBlockIndex, draft, spoiler = spoiler)
												} else {
													api.postComment(
														threadId = threadId,
														body = draft,
														parentId = replyTo?.optLong("id"),
														spoiler = spoiler,
														timestampSec = currentTimestampSec,
														imageUrl = uploadedUrl,
														postKey = postKey,
													)
												}
											}
											draft = ""
											attachedImageUri = null
											replyTo = null
											page = 0
											cursor = ""
											refresh++
										}
									}
								},
							) { Icon(painterResource(R.drawable.ic_arrow_up), "Post") }
						}
					}
				}
			}
		}
	}
}

@Composable
private fun CommentCard(
	comment: JSONObject,
	onReply: () -> Unit,
	onVote: (Int) -> Unit,
	onReact: (String) -> Unit,
) {
	val c = MaterialTheme.colorScheme
	val name = comment.optString("pseudo").ifBlank { "Reader" }
	val myVote = comment.optInt("myVote", 0)
	val score = comment.optInt("score", 0)
	Surface(shape = RoundedCornerShape(20.dp), color = c.surfaceContainerHigh) {
		Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
				AvatarBadge(name = name, avatarUrl = comment.optString("avatarUrl"), sizeDp = 32)
				Text(name, Modifier.weight(1f), color = c.primary, fontWeight = FontWeight.SemiBold)
				val ts = comment.optInt("timestampSec", -1)
				if (ts >= 0) {
					Text("${ts / 60}:${(ts % 60).toString().padStart(2, '0')}", style = MaterialTheme.typography.labelSmall, color = c.secondary)
				}
				Text(comment.optString("createdAt").take(10), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
			}
			val commentBody = if (comment.optBoolean("deleted")) "Deleted comment" else comment.optString("body")
			if (commentBody.isNotBlank()) Text(commentBody)
			val imageUrl = comment.optString("imageUrl")
			if (imageUrl.isNotBlank() && !comment.optBoolean("deleted")) {
				val resolved = resolveMediaUrl(LocalContext.current, imageUrl)
				AsyncImage(
					model = resolved,
					contentDescription = "Comment image",
					contentScale = ContentScale.Crop,
					modifier = Modifier
						.fillMaxWidth()
						.heightIn(max = 240.dp)
						.clip(RoundedCornerShape(14.dp)),
				)
			}
			Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
				TextButton(onClick = { onVote(if (myVote == 1) 0 else 1) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
					Text("▲ $score", color = if (myVote == 1) c.primary else c.onSurfaceVariant)
				}
				TextButton(onClick = { onReact("❤️") }, contentPadding = PaddingValues(horizontal = 8.dp)) {
					Text("❤️")
				}
				TextButton(onClick = onReply, contentPadding = PaddingValues(horizontal = 8.dp)) {
					Text("Reply")
				}
			}
			comment.optJSONArray("replies")?.rows()?.forEach { reply ->
				Surface(
					modifier = Modifier.fillMaxWidth().padding(start = 14.dp),
					shape = RoundedCornerShape(14.dp),
					color = c.surfaceContainerHighest,
				) {
					Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
						Text(reply.optString("pseudo").ifBlank { "Reader" }, color = c.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
						Text(reply.optString("body"), style = MaterialTheme.typography.bodyMedium)
					}
				}
			}
		}
	}
}

@Composable
internal fun SocialPostCard(
	post: JSONObject,
	onReact: (String) -> Unit,
	onVote: (Int) -> Unit = {},
	onReply: () -> Unit = {},
) {
	val c = MaterialTheme.colorScheme
	val author = post.optJSONObject("author")?.optString("pseudo").orEmpty().ifBlank { "Reader" }
	val authorAvatar = post.optJSONObject("author")?.optString("avatarUrl").orEmpty()
	val content = post.optJSONObject("content")
	val quoteObj = post.optJSONObject("quoteCard")
	var pickerOpen by remember { mutableStateOf(false) }
	val myVote = post.optInt("myVote", 0)
	val likes = post.optInt("likes", 0)
	val dislikes = post.optInt("dislikes", 0)
	val reactionsArr = post.optJSONArray("reactions")

	Surface(shape = RoundedCornerShape(20.dp), color = c.surfaceContainerHigh) {
		Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				AvatarBadge(name = author, avatarUrl = authorAvatar, sizeDp = 30)
				Text(author, color = c.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
				Text(post.optString("createdAt").take(10), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
			}
			val text = content?.optString("text").orEmpty()
			if (text.isNotBlank()) Text(text)
			val imageUrl = content?.optString("imageUrl").orEmpty()
			if (imageUrl.isNotBlank()) {
				val resolved = resolveMediaUrl(LocalContext.current, imageUrl)
				AsyncImage(
					model = resolved,
					contentDescription = "Post image",
					contentScale = ContentScale.Crop,
					modifier = Modifier
						.fillMaxWidth()
						.heightIn(max = 260.dp)
						.clip(RoundedCornerShape(14.dp)),
				)
			}
			if (quoteObj != null) {
				QuoteCardPreview(quoteDraftFromJson(quoteObj))
			}

			if (reactionsArr != null && reactionsArr.length() > 0) {
				Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
					for (i in 0 until reactionsArr.length()) {
						val r = reactionsArr.optJSONObject(i) ?: continue
						val emoji = r.optString("emoji")
						val count = r.optInt("count", 0)
						val reacted = r.optBoolean("reacted", false)
						if (emoji.isNotBlank() && count > 0) {
							Surface(
								onClick = { onReact(emoji) },
								shape = CircleShape,
								color = if (reacted) c.primaryContainer else c.surfaceContainerHighest,
							) {
								Text(
									"$emoji $count",
									style = MaterialTheme.typography.labelSmall,
									modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
								)
							}
						}
					}
				}
			}

			if (pickerOpen) {
				Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
					listOf("❤️", "🔥", "😂", "🤯", "😭").forEach { emoji ->
						Surface(
							onClick = {
								pickerOpen = false
								onReact(emoji)
							},
							shape = CircleShape,
							color = c.surfaceContainerHighest,
						) {
							Text(emoji, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
						}
					}
				}
			}

			Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
				IconButton(onClick = { pickerOpen = !pickerOpen }, modifier = Modifier.size(36.dp)) {
					Icon(
						painterResource(R.drawable.ic_emoji_mood),
						"React with emoji",
						tint = if (pickerOpen) c.primary else c.onSurfaceVariant,
						modifier = Modifier.size(20.dp),
					)
				}
				TextButton(
					onClick = { onVote(if (myVote == 1) 0 else 1) },
					contentPadding = PaddingValues(horizontal = 8.dp),
				) {
					Icon(
						painterResource(R.drawable.ic_thumb_up),
						"Like",
						tint = if (myVote == 1) c.primary else c.onSurfaceVariant,
						modifier = Modifier.size(18.dp),
					)
					if (likes > 0) {
						Spacer(Modifier.width(4.dp))
						Text("$likes", color = if (myVote == 1) c.primary else c.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
					}
				}
				TextButton(
					onClick = { onVote(if (myVote == -1) 0 else -1) },
					contentPadding = PaddingValues(horizontal = 8.dp),
				) {
					Icon(
						painterResource(R.drawable.ic_thumb_down),
						"Dislike",
						tint = if (myVote == -1) c.error else c.onSurfaceVariant,
						modifier = Modifier.size(18.dp),
					)
					if (dislikes > 0) {
						Spacer(Modifier.width(4.dp))
						Text("$dislikes", color = if (myVote == -1) c.error else c.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
					}
				}
				TextButton(
					onClick = onReply,
					contentPadding = PaddingValues(horizontal = 8.dp),
				) {
					Icon(
						painterResource(R.drawable.ic_novel_comments),
						"Reply",
						tint = c.onSurfaceVariant,
						modifier = Modifier.size(18.dp),
					)
					Spacer(Modifier.width(4.dp))
					Text("${post.optInt("replyCount", 0)}", color = c.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SocialPostRepliesSheet(
	post: JSONObject,
	onDismiss: () -> Unit,
	onReplyAdded: () -> Unit,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val c = MaterialTheme.colorScheme
	val postId = post.optLong("id")
	var replies by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
	var loading by remember { mutableStateOf(true) }
	var busy by remember { mutableStateOf(false) }
	var draft by remember { mutableStateOf("") }
	var refresh by remember { mutableIntStateOf(0) }
	var session by remember { mutableStateOf<CommunitySession?>(null) }

	LaunchedEffect(postId, refresh) {
		loading = true
		session = CommunityPrefs.loadSession(context)
		runCatching {
			replies = withContext(Dispatchers.IO) {
				CommunityClient(CommunityPrefs.serverUrl(context), session?.token.orEmpty()).getSocialPostReplies(postId)
			}
		}
		loading = false
	}

	ModalBottomSheet(onDismissRequest = onDismiss) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.fillMaxHeight(0.75f)
				.imePadding()
				.padding(horizontal = 18.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
				Text("Replies", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
				IconButton(onClick = onDismiss) { Icon(painterResource(R.drawable.ic_close), "Close") }
			}
			if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
			LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
				if (replies.isEmpty() && !loading) {
					item {
						Text("No replies yet. Start the conversation!", color = c.onSurfaceVariant, modifier = Modifier.padding(16.dp))
					}
				}
				items(replies, key = { it.optLong("id") }) { reply ->
					Surface(shape = RoundedCornerShape(16.dp), color = c.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
						Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
							Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
								AvatarBadge(
									name = reply.optString("pseudo").ifBlank { "Reader" },
									avatarUrl = reply.optString("avatar_url"),
									sizeDp = 26,
								)
								Text(reply.optString("pseudo").ifBlank { "Reader" }, color = c.primary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
							}
							Text(reply.optString("body"), style = MaterialTheme.typography.bodyMedium)
						}
					}
				}
			}
			if (session != null) {
				Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
					TextField(
						value = draft,
						onValueChange = { draft = it },
						modifier = Modifier.weight(1f),
						enabled = !busy,
						shape = RoundedCornerShape(22.dp),
						colors = communitySheetFieldColors(),
						label = { Text("Write a reply") },
					)
					FilledIconButton(
						enabled = draft.isNotBlank() && !busy,
						onClick = {
							scope.launch {
								val s = session ?: return@launch
								busy = true
								runCatching {
									withContext(Dispatchers.IO) {
										CommunityClient(s.server, s.token).replySocialPost(postId, draft)
									}
									draft = ""
									onReplyAdded()
									refresh++
								}
								busy = false
							}
						},
					) { Icon(painterResource(R.drawable.ic_arrow_up), "Reply") }
				}
			}
		}
	}
}

@Composable
private fun ReviewCard(review: JSONObject) {
	val c = MaterialTheme.colorScheme
	val name = review.optString("pseudo").ifBlank { "Reader" }
	val rating = review.optInt("rating", 5)
	Surface(shape = RoundedCornerShape(20.dp), color = c.surfaceContainerHigh) {
		Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
				Text(name, color = c.primary, fontWeight = FontWeight.SemiBold)
				Text("${"★".repeat(rating)}${"☆".repeat(5 - rating)}", color = c.primary)
			}
			Text(review.optString("body"))
		}
	}
}

@Composable
internal fun AvatarBadge(name: String, avatarUrl: String, sizeDp: Int = 36) {
	val c = MaterialTheme.colorScheme
	val context = LocalContext.current
	Surface(Modifier.size(sizeDp.dp), shape = CircleShape, color = c.primaryContainer) {
		if (avatarUrl.isNotBlank()) {
			AsyncImage(
				model = resolveMediaUrl(context, avatarUrl),
				contentDescription = name,
				contentScale = ContentScale.Crop,
				modifier = Modifier.fillMaxSize().clip(CircleShape),
			)
		} else {
			Box(contentAlignment = Alignment.Center) {
				Text(name.take(1).uppercase(), fontWeight = FontWeight.Bold, color = c.onPrimaryContainer)
			}
		}
	}
}

private fun resolveMediaUrl(context: android.content.Context, url: String): String =
	if (url.startsWith("http://") || url.startsWith("https://")) url
	else CommunityPrefs.serverUrl(context) + if (url.startsWith("/")) url else "/$url"

@Composable
private fun communitySheetFieldColors() = TextFieldDefaults.colors(
	focusedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
	unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
	focusedIndicatorColor = Color.Transparent,
	unfocusedIndicatorColor = Color.Transparent,
	disabledIndicatorColor = Color.Transparent,
)
