package org.koitharu.kotatsu.reader.ui.epub

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R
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
	var open by remember { mutableStateOf(false) }
	var openFeed by remember { mutableStateOf(false) }
	var openQuotes by remember { mutableStateOf(false) }

	LaunchedEffect(server, open) {
		val session = CommunityPrefs.loadSession(context)
		account = session?.name.orEmpty()
		provider = session?.provider.orEmpty()
	}

	SettingsItem(
		title = "Community profile",
		subtitle = if (account.isNotBlank()) "$account · ${provider.ifBlank { "email" }}" else "Sign in with Google, GitHub, or Email",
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
	var serverInput by remember { mutableStateOf(server) }
	var error by remember { mutableStateOf("") }
	var busy by remember { mutableStateOf(false) }
	val c = MaterialTheme.colorScheme

	ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
		LazyColumn(
			Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
			contentPadding = PaddingValues(bottom = 24.dp),
		) {
			item {
				Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
					Surface(shape = RoundedCornerShape(20.dp), color = c.primaryContainer) {
						Icon(painterResource(R.drawable.ic_novel_comments), null, Modifier.padding(15.dp).size(26.dp), tint = c.onPrimaryContainer)
					}
					Column(Modifier.weight(1f)) {
						Text("Yugen Community", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
						Text(account.ifBlank { "Anime, Manga & Novel Discussions" }, color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
					}
					IconButton({ open = false }) { Icon(painterResource(R.drawable.ic_close), "Close") }
				}
			}

			item {
				OutlinedTextField(
					value = serverInput,
					onValueChange = { serverInput = it },
					label = { Text("Community server URL") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth(),
					trailingIcon = {
						TextButton(onClick = {
							if (CommunityPrefs.isValidServerUrl(serverInput)) {
								CommunityPrefs.setServerUrl(context, serverInput)
								server = CommunityPrefs.serverUrl(context)
								error = ""
							} else {
								error = "Enter a valid https:// (or localhost) server URL."
							}
						}) { Text("Save") }
					},
				)
			}

			if (account.isNotBlank()) {
				item {
					Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
						Button({ open = false; openFeed = true }, Modifier.fillMaxWidth()) { Text("Open Community Feed") }
						FilledTonalButton({ open = false; openQuotes = true }, Modifier.fillMaxWidth()) { Text("My Quote Cards") }
						TextButton(
							onClick = {
								scope.launch {
									CommunityPrefs.clearSession(context)
									account = ""
									provider = ""
								}
							},
							modifier = Modifier.fillMaxWidth(),
						) { Text("Sign out on this device") }
					}
				}
			} else {
				item {
					Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
						Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
							OutlinedButton(
								onClick = { CommunityPrefs.launchOAuthSignIn(context, "google") },
								modifier = Modifier.weight(1f),
								enabled = !busy,
							) { Text("Google") }
							OutlinedButton(
								onClick = { CommunityPrefs.launchOAuthSignIn(context, "github") },
								modifier = Modifier.weight(1f),
								enabled = !busy,
							) { Text("GitHub") }
						}

						HorizontalDivider()

						Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							FilterChip(selected = !isRegister, onClick = { isRegister = false }, label = { Text("Email Sign In") })
							FilterChip(selected = isRegister, onClick = { isRegister = true }, label = { Text("Create Account") })
						}

						val colors = communityFieldColors()
						if (isRegister) {
							TextField(
								value = pseudo,
								onValueChange = { pseudo = it },
								modifier = Modifier.fillMaxWidth(),
								label = { Text("Display name") },
								singleLine = true,
								enabled = !busy,
								shape = RoundedCornerShape(20.dp),
								colors = colors,
							)
						}
						TextField(
							value = email,
							onValueChange = { email = it },
							modifier = Modifier.fillMaxWidth(),
							label = { Text("Email") },
							leadingIcon = { Icon(painterResource(R.drawable.ic_account_circle), null) },
							singleLine = true,
							enabled = !busy,
							shape = RoundedCornerShape(20.dp),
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
							shape = RoundedCornerShape(20.dp),
							colors = colors,
							singleLine = true,
							enabled = !busy,
							keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
							visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
						)
						if (error.isNotEmpty()) Text(error, color = c.error)
						if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

						Button(
							onClick = {
								val base = serverInput.trim().trimEnd('/')
								if (!CommunityPrefs.isValidServerUrl(base)) {
									error = "Enter a valid server URL."
									return@Button
								}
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
										server = base
										error = ""
									} catch (e: CancellationException) {
										throw e
									} catch (e: CommunityError) {
										error = e.message.orEmpty()
									} catch (_: Exception) {
										error = "Sign-in failed. Check the server URL, email and password."
									} finally {
										busy = false
									}
								}
							},
							modifier = Modifier.fillMaxWidth().height(50.dp),
							enabled = !busy && email.isNotBlank() && password.isNotBlank(),
						) { Text(if (isRegister) "Create Account" else "Sign in with Email") }
					}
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
		onDismiss = { state.discussion = "" },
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
