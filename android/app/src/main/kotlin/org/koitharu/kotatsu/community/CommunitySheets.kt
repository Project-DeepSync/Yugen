package org.koitharu.kotatsu.community

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
	sectionImage: android.graphics.Bitmap? = null,
	feedMediaType: CommunityMediaType? = null,
	embedded: Boolean = false,
	paragraphText: ((Int) -> String)? = null,
	jumpToParagraph: ((Int) -> Boolean)? = null,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val c = MaterialTheme.colorScheme
	fun jumpAction(block: Int?): (() -> Unit)? {
		if (block == null || jumpToParagraph == null) return null
		return {
			if (jumpToParagraph(block)) onDismiss()
			else android.widget.Toast.makeText(context, "Passage unavailable", android.widget.Toast.LENGTH_SHORT).show()
		}
	}
	val activeTab = if (target == null && initialTab in listOf("Feed", "Community")) "Feed" else "Comments"
	var showReview by remember(target) { mutableStateOf(false) }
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
	var page by remember(target, activeTab, passageBlockIndex) { mutableIntStateOf(0) }
	var cursor by remember(target, activeTab) { mutableStateOf("") }
	var more by remember { mutableStateOf(false) }
	val collapsed = remember(target, activeTab, passageBlockIndex) { mutableStateListOf<Long>() }
	val entries = remember(target, activeTab, passageBlockIndex) { mutableStateListOf<JSONObject>() }

	var draft by remember { mutableStateOf("") }
	var poll by remember(target, activeTab) { mutableStateOf(emptyList<String>()) }
	val commentTitle = when {
		target?.isMovie == true -> "Movie Comments"
		target?.mediaType == CommunityMediaType.ANIME || target?.mediaType == CommunityMediaType.MOVIES -> "Episode Comments"
		else -> "Chapter Comments"
	}
	var spoiler by remember { mutableStateOf(false) }
	var replyTo by remember { mutableStateOf<JSONObject?>(null) }
	var quoteForgeOpen by remember { mutableStateOf(false) }
	val media = rememberDraftMedia(activeTab)
	val pageNumber = passageBlockIndex?.takeIf { target?.mediaType == CommunityMediaType.MANGA }?.plus(1)
	var crop by remember(sectionImage) { mutableStateOf(sectionImage) }
	val uploadCrop = rememberPreparedUpload(sectionImage)
	var uploadedCrop by remember(crop) { mutableStateOf<String?>(null) }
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

	var myId by remember(session) { mutableLongStateOf(0L) }
	var discussion by remember { mutableStateOf<JSONObject?>(null) }
	val actions: Api = { path, method, body, done ->
		scope.launch {
			attempt {
				val result = withContext(Dispatchers.IO) {
					CommunityClient(CommunityPrefs.serverUrl(context), session?.token.orEmpty()).request(path, method, body)
				}
				done(JSONObject(result))
				if (path.endsWith("/report")) android.widget.Toast.makeText(context, "Report sent", android.widget.Toast.LENGTH_SHORT).show()
			}
		}
	}
	LaunchedEffect(session) {
		if (session != null) actions("users/me", "GET", null) { myId = it.optLong("id") }
	}
	val reload: () -> Unit = { page = 0; cursor = ""; replyTo = null; refresh++ }

	LaunchedEffect(sessionLoaded, session, target, activeTab, passageBlockIndex, refresh) {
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
				}
			}
		}
	}

	if (showReview && target != null) {
		StarReview(workId, myId, target.workTitle) { showReview = false }
	}

	if (quoteForgeOpen && target != null) {
		QuoteCardForgeSheet(
			initialDraft = QuoteCardDraft(
				quotedText = passageExcerpt,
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

	DiscussionContainer(embedded, onDismiss) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.fillMaxHeight(if (embedded) 1f else .88f)
				.imePadding()
				.then(if (embedded) Modifier.navigationBarsPadding().padding(top = 8.dp) else Modifier)
				.padding(horizontal = 18.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			discussion?.let { post ->
				if (error.isNotBlank()) Text(error, color = c.error)
				Thread(post, myId, actions) { discussion = null; reload() }
				return@Column
			}
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
				Column(Modifier.weight(1f)) {
					val title = when {
						activeTab == "Feed" -> "Community Feed"
						pageNumber != null -> "Page $pageNumber"
						passageBlockIndex != null -> "Comments"
						total > 0 -> "$commentTitle · $total"
						else -> commentTitle
					}
					Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
					if (target != null && activeTab != "Feed") {
						Text("${target.mediaType.name.lowercase().replaceFirstChar { it.uppercase() }} · ${target.chapterTitle}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1)
					}
				}
				if (passageBlockIndex != null) {
					Surface(shape = CircleShape, color = c.primaryContainer) {
						Text(total.toString(), Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
							color = c.onPrimaryContainer, style = MaterialTheme.typography.labelLarge)
					}
				}
				if (target != null && (passageBlockIndex == null || passageExcerpt.isNotBlank())) {
					FilledTonalIconButton(onClick = { quoteForgeOpen = true }) {
						Icon(painterResource(R.drawable.ic_edit), "Create quote card")
					}
				}
				FilledTonalIconButton(onClick = onDismiss) {
					Icon(painterResource(R.drawable.ic_close), "Close")
				}
			}

			if (passageExcerpt.isNotBlank() && activeTab == "Comments") {
				PassageExcerpt(passageExcerpt, jumpAction(passageBlockIndex))
			}
			crop?.let { image ->
				Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp)) {
					androidx.compose.foundation.Image(image.asImageBitmap(), "Selected section",
						Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)
					Text("Section attached", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
					IconButton({ crop = null }, enabled = !busy) { Icon(painterResource(R.drawable.ic_close), "Remove section") }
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
				val rows = if (activeTab == "Comments") commentRows(entries, collapsed) else entries.map { CommentRow(0, it) }
				LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (activeTab == "Comments") 0.dp else 10.dp)) {
					if (entries.isEmpty() && !busy) {
						item {
							Surface(shape = RoundedCornerShape(20.dp), color = c.surfaceContainerHigh) {
								Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
									Text(
										when (activeTab) {
											"Feed" -> "No community posts yet"
											else -> "Start the discussion"
										},
										style = MaterialTheme.typography.titleMedium,
									)
									Text("Be the first to share your thoughts!", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
								}
							}
						}
					}

					items(rows, key = { "$activeTab-${it.comment.optLong("id")}" }) { (depth, entry, opId) ->
						when (activeTab) {
							"Comments" -> {
								if (depth == 0) HorizontalDivider(color = c.outlineVariant.copy(alpha = .5f))
								if (depth == 0 && passageBlockIndex == null && !entry.isNull("blockIndex")) {
									val block = entry.optInt("blockIndex")
									if (target?.mediaType == CommunityMediaType.MANGA) {
										Text("Page ${block + 1}", Modifier.padding(start = 12.dp, top = 8.dp),
											style = MaterialTheme.typography.labelMedium, color = c.primary)
									} else {
										val excerpt = remember(target, block) { paragraphText?.invoke(block).orEmpty() }
										if (excerpt.isNotBlank()) PassageExcerpt(excerpt, jumpAction(block))
									}
								}
								CommunityReply(entry, depth, "chapter", myId, actions, collapsed, opId, reload) { replyTo = it }
							}
							"Feed" -> {
								val id = entry.optLong("id")
								val author = entry.optJSONObject("author")?.optLong("id") ?: 0L
								val path = "forum/social/$id"
								SocialPostCard(
									post = entry,
									onReact = { emoji ->
										scope.launch {
											val s = session ?: return@launch
											attempt {
												withContext(Dispatchers.IO) { CommunityClient(s.server, s.token).reactSocialPost(id, emoji) }
												reload()
											}
										}
									},
									onVote = { value -> actions("social/posts/$id/vote", "PUT", JSONObject().put("value", value)) { reload() } },
									onReply = {
										discussion = JSONObject().put("kind", "social").put("id", id).put("user_id", author)
											.put("pseudo", entry.optJSONObject("author")?.optString("pseudo"))
											.put("body", entry.optJSONObject("content")?.optString("text"))
											.put("image_url", entry.optJSONObject("content")?.optString("imageUrl"))
											.put("replies", entry.optInt("replyCount")).put("spoiler", entry.optBoolean("spoiler"))
									},
									menu = { More(author == myId, path, author, actions, reload) { reportContent(actions, path) } },
								)
							}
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
					if (target != null) TextButton(onClick = { showReview = true }) {
						Icon(painterResource(R.drawable.ic_star_rate), null)
						Text("Rate and review")
					}
					Surface(shape = RoundedCornerShape(16.dp), color = c.surfaceContainerHigh) {
						Text(
							"Sign in via Settings → Community profile (GitHub or Email) to post.",
							modifier = Modifier.fillMaxWidth().padding(12.dp),
							style = MaterialTheme.typography.bodySmall,
							color = c.onSurfaceVariant,
							textAlign = TextAlign.Center,
						)
					}
				} else {
					Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 12.dp)) {
						replyTo?.let { parent ->
							Row(verticalAlignment = Alignment.CenterVertically) {
								Text("Replying to ${parent.optString("pseudo", "Reader")}", style = MaterialTheme.typography.labelSmall, color = c.primary, modifier = Modifier.weight(1f))
								TextButton(onClick = { replyTo = null }) { Text("Cancel") }
							}
						}
						Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
							if (crop == null) MediaTools(media, commentImages = true, busy = busy) { draft += it }
							else {
								var emoji by remember { mutableStateOf(false) }
								IconButton({ emoji = true }) { Icon(painterResource(R.drawable.ic_emoji_mood), "Emoji") }
								if (emoji) EmojiPicker(close = { emoji = false }) { draft += it; emoji = false }
							}
							if (target != null) {
								IconButton(onClick = { showReview = true }, enabled = workId > 0L) {
									Icon(painterResource(R.drawable.ic_star_rate), "Rate and review")
								}
								PollAttachment(poll) { poll = it }
							}

						}
						Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
							KeyboardMedia(media) {
								MentionField(outlined = true,
									value = draft,
									onValueChange = { draft = it },
									modifier = Modifier.weight(1f).then(media.receiver()),
									enabled = !busy,
									maxLines = 4,
									shape = RoundedCornerShape(24.dp),
									placeholder = { Text(if (activeTab == "Feed") "Share with community" else if (poll.isNotEmpty()) "Poll question" else "Add a comment") },
								)
							}
							IconButton(
								enabled = (draft.isNotBlank() || media.url.isNotEmpty() || crop != null) && (poll.isEmpty() || draft.isNotBlank()) && !busy && !media.uploading && (activeTab == "Feed" || threadId > 0L),
								onClick = {
									scope.launch {
										val s = session ?: return@launch
										attempt {
											val api = CommunityClient(s.server, s.token)
											val uploadedUrl = crop?.let { image ->
												uploadedCrop ?: uploadCrop(api) {
													val bytes = java.io.ByteArrayOutputStream()
													check(image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, bytes))
													prepareCommunityImage(bytes.toByteArray().inputStream())
												}.also { uploadedCrop = it }
											} ?: media.url.takeIf { it.isNotEmpty() }
											withContext(Dispatchers.IO) {
												if (activeTab == "Feed") {
													api.postSocial(
														draft,
														spoiler = spoiler,
														imageUrl = uploadedUrl,
														postKey = postKey,
														mediaType = feedMediaType ?: target?.mediaType ?: CommunityMediaType.NOVEL,
													)
												} else if (passageBlockIndex != null && pageNumber == null && uploadedUrl == null && replyTo == null && poll.isEmpty()) {
													api.postPassageComment(threadId, passageBlockIndex, draft, spoiler = spoiler)
												} else {
													api.postComment(
														threadId = threadId,
														body = draft,
														parentId = replyTo?.optLong("id"),
														blockIndex = passageBlockIndex,
														pageNumber = pageNumber,
														poll = poll,
														spoiler = spoiler,
														timestampSec = currentTimestampSec,
														imageUrl = uploadedUrl,
														postKey = postKey,
													)
												}
											}
											draft = ""
											poll = emptyList()
											crop = null
											media.clear()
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiscussionContainer(embedded: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
	if (embedded) {
		androidx.activity.compose.BackHandler(onBack = onDismiss)
		Surface(Modifier.fillMaxSize(), content = content)
	} else {
		ModalBottomSheet(
			onDismissRequest = onDismiss,
			sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
		) { content() }
	}
}

@Composable
internal fun SocialPostCard(
	post: JSONObject,
	onReact: (String) -> Unit,
	onVote: (Int) -> Unit = {},
	onReply: () -> Unit = {},
	menu: @Composable () -> Unit = {},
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
				val profileContext = LocalContext.current
				val memberId = post.optJSONObject("author")?.optLong("id") ?: 0L
				val profileLink = Modifier.clickable(enabled = memberId > 0) { openProfile(profileContext,memberId) }
				Box(profileLink) { AvatarBadge(name = author, avatarUrl = authorAvatar, sizeDp = 30) }
				Text(author, color = c.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).then(profileLink))
				Text(post.optString("createdAt").take(10), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
				menu()
			}
			val text = content?.optString("text").orEmpty()
			if (text.isNotBlank()) CommunityText(text)
			val imageUrl = content?.optString("imageUrl").orEmpty()
			if (imageUrl.isNotBlank()) {
				val resolved = resolveMediaUrl(LocalContext.current, imageUrl)
				CommunityImage(resolved)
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
	val media = rememberDraftMedia(postId)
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
							CommunityText(reply.optString("body"))
						}
					}
				}
			}
			if (session != null) {
				Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) { MediaTools(media, commentImages = true, busy = busy) { draft += it } }
				Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
					KeyboardMedia(media) {
						MentionField(
							value = draft,
							onValueChange = { draft = it },
							modifier = Modifier.weight(1f).then(media.receiver()),
							enabled = !busy,
							shape = RoundedCornerShape(22.dp),
							colors = communitySheetFieldColors(),
							label = { Text("Write a reply") },
						)
					}
					FilledIconButton(
						enabled = (draft.isNotBlank() || media.url.isNotEmpty()) && !media.uploading && !busy,
						onClick = {
							scope.launch {
								val s = session ?: return@launch
								busy = true
								runCatching {
									withContext(Dispatchers.IO) {
										CommunityClient(s.server, s.token).replySocialPost(postId, media.body(draft))
									}
									draft = ""; media.clear()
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


@Composable
private fun PassageExcerpt(passageExcerpt: String, onJump: (() -> Unit)?) {
	val c = MaterialTheme.colorScheme
	var expanded by remember(passageExcerpt) { mutableStateOf(false) }
	Surface(shape = RoundedCornerShape(18.dp), color = c.primary.copy(alpha = .08f),
		modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).combinedClickable(
			onClick = { expanded = !expanded }, onLongClickLabel = "Jump to passage", onLongClick = onJump,
		)) {
		Row(Modifier.height(IntrinsicSize.Min).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
			Spacer(Modifier.width(3.dp).fillMaxHeight().background(c.primary, CircleShape))
			Text("“$passageExcerpt”", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
				fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
				color = c.onSurface, maxLines = if (expanded) 7 else 3,
				overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
		}
	}
}
