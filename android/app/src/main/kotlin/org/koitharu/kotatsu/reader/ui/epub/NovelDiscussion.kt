package org.koitharu.kotatsu.reader.ui.epub

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.community.AvatarBadge
import org.koitharu.kotatsu.community.CommunityClient
import org.koitharu.kotatsu.community.CommunityDiscussionSheet
import org.koitharu.kotatsu.community.CommunityError
import org.koitharu.kotatsu.community.CommunityMediaType
import org.koitharu.kotatsu.community.CommunityPrefs
import org.koitharu.kotatsu.community.CommunityTarget
import org.koitharu.kotatsu.community.QuoteCardGallerySheet
import org.koitharu.kotatsu.settings.compose.SettingsItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityProfile(shape: androidx.compose.ui.graphics.Shape) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var server by remember { mutableStateOf(CommunityPrefs.serverUrl(context)) }
	var account by remember { mutableStateOf("") }
	var provider by remember { mutableStateOf("") }
	var avatarUrl by remember { mutableStateOf("") }
	var open by remember { mutableStateOf(false) }
	var openFeed by remember { mutableStateOf(false) }
	var openQuotes by remember { mutableStateOf(false) }

	LaunchedEffect(server, open) {
		val session = CommunityPrefs.loadSession(context)
		account = session?.name.orEmpty()
		provider = session?.provider.orEmpty()
		avatarUrl = session?.avatarUrl.orEmpty()
	}

	SettingsItem(
		title = "Community profile",
		subtitle = if (account.isNotBlank()) "$account · ${provider.ifBlank { "email" }}" else "Sign in with GitHub or Email",
		icon = R.drawable.ic_novel_comments,
		shape = shape,
		onClick = { open = true },
	)

	if (openFeed) {
		CommunityDiscussionSheet(
			target = null,
			initialTab = "Feed",
			onDismiss = { openFeed = false },
		)
	}
	if (openQuotes) {
		QuoteCardGallerySheet(onDismiss = { openQuotes = false })
	}
	if (!open) return

	var isRegister by remember { mutableStateOf(false) }
	var showPassword by remember { mutableStateOf(false) }
	var email by remember { mutableStateOf("") }
	var password by remember { mutableStateOf("") }
	var pseudo by remember { mutableStateOf("") }
	var error by remember { mutableStateOf("") }
	var busy by remember { mutableStateOf(false) }
	val c = MaterialTheme.colorScheme
	val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
		if (uri == null) return@rememberLauncherForActivityResult
		busy = true
		error = ""
		scope.launch {
			try {
				val session = CommunityPrefs.loadSession(context)
				if (session != null) {
					val updatedUrl = withContext(Dispatchers.IO) {
						val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
						val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
							?: throw CommunityError("Could not read selected image.")
						val api = CommunityClient(session.server, session.token)
						val uploaded = api.uploadImage(bytes, mime)
						val userObj = api.updateProfile(avatarUrl = uploaded)
						userObj.optString("avatarUrl", uploaded)
					}
					CommunityPrefs.saveSession(context, session.copy(avatarUrl = updatedUrl))
					avatarUrl = updatedUrl
				}
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				error = e.message ?: "Failed to update profile picture."
			} finally {
				busy = false
			}
		}
	}

	ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
		LazyColumn(
			Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp),
			verticalArrangement = Arrangement.spacedBy(14.dp),
			contentPadding = PaddingValues(bottom = 26.dp),
		) {
			item {
				Surface(
					shape = RoundedCornerShape(24.dp),
					color = c.surfaceContainerHigh,
					modifier = Modifier.fillMaxWidth(),
				) {
					Row(
						modifier = Modifier.padding(16.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(14.dp),
					) {
						if (account.isNotBlank()) {
							AvatarBadge(name = account, avatarUrl = avatarUrl, sizeDp = 48)
						} else {
							Surface(shape = RoundedCornerShape(16.dp), color = c.primaryContainer) {
								Icon(
									painterResource(R.drawable.ic_novel_comments),
									null,
									Modifier.padding(12.dp).size(26.dp),
									tint = c.onPrimaryContainer,
								)
							}
						}
						Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
							Text("Yugen Community", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
							Text(
								if (account.isNotBlank()) "Signed in as $account · ${provider.ifBlank { "email" }}"
								else "Anime, Manga & Novel Discussions",
								color = c.onSurfaceVariant,
								style = MaterialTheme.typography.bodySmall,
							)
						}
						FilledTonalIconButton(onClick = { open = false }, modifier = Modifier.size(36.dp)) {
							Icon(painterResource(R.drawable.ic_close), "Close", modifier = Modifier.size(18.dp))
						}
					}
				}
			}

			if (account.isNotBlank()) {
				item {
					Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
						if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
						if (error.isNotEmpty()) Text(error, color = c.error, style = MaterialTheme.typography.bodySmall)
						Button(
							onClick = { open = false; openFeed = true },
							modifier = Modifier.fillMaxWidth().height(50.dp),
							shape = RoundedCornerShape(16.dp),
						) { Text("Open Community Feed", fontWeight = FontWeight.SemiBold) }
						FilledTonalButton(
							onClick = { open = false; openQuotes = true },
							modifier = Modifier.fillMaxWidth().height(50.dp),
							shape = RoundedCornerShape(16.dp),
						) { Text("My Quote Cards", fontWeight = FontWeight.SemiBold) }
						OutlinedButton(
							onClick = { avatarPicker.launch("image/*") },
							modifier = Modifier.fillMaxWidth().height(48.dp),
							shape = RoundedCornerShape(16.dp),
							enabled = !busy,
						) { Text("Change Profile Picture", fontWeight = FontWeight.SemiBold) }
						TextButton(
							onClick = {
								scope.launch {
									CommunityPrefs.clearSession(context)
									account = ""
									provider = ""
									avatarUrl = ""
								}
							},
							modifier = Modifier.fillMaxWidth(),
						) { Text("Sign out on this device", color = c.error) }
					}
				}
			} else {
				item {
					Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
						FilledTonalButton(
							onClick = {
								busy = true
								error = ""
								scope.launch {
									try {
										val existingToken = withContext(Dispatchers.IO) {
											CommunityPrefs.existingGithubToken(context)
										}
										if (!existingToken.isNullOrBlank()) {
											val session = withContext(Dispatchers.IO) {
												CommunityClient(CommunityPrefs.DEFAULT_SERVER).loginGitHubToken(existingToken)
											}
											CommunityPrefs.saveSession(context, session)
											account = session.name
											provider = session.provider
											avatarUrl = session.avatarUrl
											server = CommunityPrefs.DEFAULT_SERVER
										} else {
											CommunityPrefs.launchOAuthSignIn(context, "github")
										}
									} catch (e: CancellationException) {
										throw e
									} catch (_: Exception) {
										CommunityPrefs.launchOAuthSignIn(context, "github")
									} finally {
										busy = false
									}
								}
							},
							modifier = Modifier.fillMaxWidth().height(52.dp),
							shape = RoundedCornerShape(16.dp),
							enabled = !busy,
						) {
							Icon(painterResource(R.drawable.ic_github), null, modifier = Modifier.size(20.dp))
							Spacer(Modifier.width(10.dp))
							Text("Continue with GitHub", fontWeight = FontWeight.SemiBold)
						}

						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(12.dp),
							modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
						) {
							HorizontalDivider(Modifier.weight(1f), color = c.outlineVariant.copy(alpha = 0.5f))
							Text("or with email", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
							HorizontalDivider(Modifier.weight(1f), color = c.outlineVariant.copy(alpha = 0.5f))
						}

						Surface(
							shape = RoundedCornerShape(16.dp),
							color = c.surfaceContainerHighest,
							modifier = Modifier.fillMaxWidth(),
						) {
							Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
								listOf(false to "Sign In", true to "Create Account").forEach { (reg, label) ->
									val selected = isRegister == reg
									Surface(
										onClick = { isRegister = reg; error = "" },
										shape = RoundedCornerShape(12.dp),
										color = if (selected) c.primary else Color.Transparent,
										contentColor = if (selected) c.onPrimary else c.onSurfaceVariant,
										modifier = Modifier.weight(1f).height(40.dp),
									) {
										Box(contentAlignment = Alignment.Center) {
											Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
										}
									}
								}
							}
						}

						val colors = communityFieldColors()
						if (isRegister) {
							TextField(
								value = pseudo,
								onValueChange = { pseudo = it },
								modifier = Modifier.fillMaxWidth(),
								label = { Text("Display name") },
								leadingIcon = { Icon(painterResource(R.drawable.ic_account_circle), null) },
								singleLine = true,
								enabled = !busy,
								shape = RoundedCornerShape(16.dp),
								colors = colors,
							)
						}
						TextField(
							value = email,
							onValueChange = { email = it },
							modifier = Modifier.fillMaxWidth(),
							label = { Text("Email address") },
							leadingIcon = { Icon(painterResource(R.drawable.ic_account_circle), null) },
							singleLine = true,
							enabled = !busy,
							shape = RoundedCornerShape(16.dp),
							colors = colors,
							keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
						)
						TextField(
							value = password,
							onValueChange = { password = it },
							modifier = Modifier.fillMaxWidth(),
							label = { Text("Password") },
							leadingIcon = { Icon(painterResource(R.drawable.ic_lock), null) },
							trailingIcon = {
								IconButton({ showPassword = !showPassword }) {
									Icon(
										painterResource(if (showPassword) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
										if (showPassword) "Hide password" else "Show password",
									)
								}
							},
							shape = RoundedCornerShape(16.dp),
							colors = colors,
							singleLine = true,
							enabled = !busy,
							keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
							visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
						)
						if (error.isNotEmpty()) {
							Surface(
								shape = RoundedCornerShape(12.dp),
								color = c.errorContainer,
								modifier = Modifier.fillMaxWidth(),
							) {
								Text(
									error,
									color = c.onErrorContainer,
									style = MaterialTheme.typography.bodySmall,
									modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
								)
							}
						}
						if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

						Button(
							onClick = {
								val base = CommunityPrefs.DEFAULT_SERVER
								busy = true
								val pw = password
								password = ""
								scope.launch {
									try {
										val session = withContext(Dispatchers.IO) {
											val api = CommunityClient(base)
											if (isRegister) api.registerEmail(email, pw, pseudo) else api.loginEmail(email, pw)
										}
										CommunityPrefs.saveSession(context, session)
										account = session.name
										provider = session.provider
										avatarUrl = session.avatarUrl
										server = base
										error = ""
									} catch (e: CancellationException) {
										throw e
									} catch (e: CommunityError) {
										error = e.message.orEmpty()
									} catch (_: Exception) {
										error = "Sign-in failed. Check your email and password."
									} finally {
										busy = false
									}
								}
							},
							modifier = Modifier.fillMaxWidth().height(52.dp),
							shape = RoundedCornerShape(16.dp),
							enabled = !busy && email.isNotBlank() && password.isNotBlank(),
						) { Text(if (isRegister) "Create Account" else "Sign In", fontWeight = FontWeight.SemiBold) }
					}
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PassageActionSheet(
	state: NovelChromeState,
	blockIndex: Int,
	paragraphText: String,
	onDismiss: () -> Unit,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val c = MaterialTheme.colorScheme
	var reactedEmoji by remember { mutableStateOf("") }
	var scaleVisible by remember { mutableStateOf(false) }
	LaunchedEffect(Unit) { scaleVisible = true }

	ModalBottomSheet(onDismissRequest = onDismiss) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 20.dp)
				.padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(14.dp),
		) {
			androidx.compose.animation.AnimatedVisibility(
				visible = scaleVisible,
				enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) +
					androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(220)) { it / 4 },
			) {
				Surface(
					shape = RoundedCornerShape(18.dp),
					color = c.surfaceContainerHigh,
					modifier = Modifier.fillMaxWidth(),
				) {
					Text(
						text = "“$paragraphText”",
						style = MaterialTheme.typography.bodyMedium,
						color = c.onSurface,
						maxLines = 4,
						overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
						modifier = Modifier.padding(14.dp),
					)
				}
			}

			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.SpaceEvenly,
			) {
				listOf("❤️", "🔥", "😂", "🤯", "😭").forEach { emoji ->
					val selected = reactedEmoji == emoji
					FilledTonalButton(
						onClick = {
							reactedEmoji = emoji
							scope.launch {
								val session = CommunityPrefs.loadSession(context) ?: return@launch
								if (state.communityBook.isBlank() || state.communityChapter.isBlank()) return@launch
								withContext(Dispatchers.IO) {
									runCatching {
										val api = CommunityClient(session.server, session.token)
										val resolved = api.resolveThread(
											CommunityTarget(
												mediaType = CommunityMediaType.NOVEL,
												source = state.communitySource.ifBlank { "novel" },
												workKey = state.communityBook,
												workTitle = state.workTitle.ifBlank { state.chapterTitle },
												coverUrl = state.coverUrl,
												publicUrl = state.communityBook,
												chapterKey = state.communityChapter,
												chapterTitle = state.chapterTitle,
											),
										)
										val threadId = resolved.optLong("threadId")
										if (threadId > 0L) api.reactPassage(threadId, blockIndex, emoji)
									}
								}
							}
						},
						contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
						colors = if (selected) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
					) { Text(emoji) }
				}
			}

			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(10.dp),
			) {
				FilledTonalButton(
					onClick = {
						onDismiss()
						state.quoteDraft = org.koitharu.kotatsu.community.QuoteCardDraft(
							quotedText = paragraphText,
							workTitle = state.workTitle,
							chapterTitle = state.chapterTitle,
							coverUrl = state.coverUrl,
							mediaType = CommunityMediaType.NOVEL,
							source = state.communitySource,
							workKey = state.communityBook,
						)
					},
					modifier = Modifier.weight(1f).height(48.dp),
					shape = RoundedCornerShape(16.dp),
				) {
					Icon(painterResource(R.drawable.ic_edit), null, modifier = Modifier.size(18.dp))
					Spacer(Modifier.width(8.dp))
					Text("Quote card")
				}
				Button(
					onClick = {
						onDismiss()
						state.passageBlockIndex = blockIndex
						state.passageExcerpt = paragraphText
						state.discussion = "Comments"
					},
					modifier = Modifier.weight(1f).height(48.dp),
					shape = RoundedCornerShape(16.dp),
				) {
					Icon(painterResource(R.drawable.ic_novel_comments), null, modifier = Modifier.size(18.dp))
					Spacer(Modifier.width(8.dp))
					Text("Comments")
				}
			}
		}
	}
}

@Composable
internal fun NovelDiscussion(state: NovelChromeState) {
	val book = state.communityBook
	val chapter = state.communityChapter
	val target = remember(book, chapter, state.chapterTitle) {
		if (book.isBlank() || chapter.isBlank()) null
		else CommunityTarget(
			mediaType = CommunityMediaType.NOVEL,
			source = state.communitySource.ifBlank { "novel" },
			workKey = book,
			workTitle = state.workTitle.ifBlank { state.chapterTitle },
			coverUrl = state.coverUrl,
			publicUrl = book,
			chapterKey = chapter,
			chapterTitle = state.chapterTitle,
			chapterNumber = state.chapterNumber.toFloat(),
		)
	}
	CommunityDiscussionSheet(
		target = target,
		initialTab = state.discussion,
		onDismiss = {
			state.discussion = ""
			state.passageBlockIndex = null
			state.passageExcerpt = ""
		},
		passageBlockIndex = state.passageBlockIndex,
		passageExcerpt = state.passageExcerpt,
	)
}

@Composable
private fun communityFieldColors() = TextFieldDefaults.colors(
	focusedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .45f),
	unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
	focusedIndicatorColor = Color.Transparent,
	unfocusedIndicatorColor = Color.Transparent,
	disabledIndicatorColor = Color.Transparent,
	focusedLeadingIconColor = MaterialTheme.colorScheme.primary,
)
