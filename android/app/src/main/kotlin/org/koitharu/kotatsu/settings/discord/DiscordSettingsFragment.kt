package org.koitharu.kotatsu.settings.discord

import android.os.Bundle
import org.koitharu.kotatsu.scrobbling.discord.data.DiscordAppClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koitharu.kotatsu.core.util.ext.processLifecycleScope
import org.koitharu.kotatsu.settings.compose.ActionSettingsItem
import org.koitharu.kotatsu.BuildConfig
import org.json.JSONObject
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.settings.compose.InfoSettingsItem
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.DropSauceTheme
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.SettingsScaffold
import org.koitharu.kotatsu.settings.compose.SwitchSettingsItem
import org.koitharu.kotatsu.settings.compose.rememberBooleanPref

@AndroidEntryPoint
class DiscordSettingsFragment : BaseComposeSettingsFragment(R.string.discord) {

	@javax.inject.Inject lateinit var client: org.koitharu.kotatsu.scrobbling.discord.data.DiscordAppClient

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
		ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				DropSauceTheme {
					var enabled by rememberBooleanPref(AppSettings.KEY_DISCORD_RPC, false)
					val status by client.status.collectAsState()
					val events by client.events.collectAsState()
					val available = client.isAvailable
					SettingsScaffold {
						item {
							SettingsGroup {
								item { pos ->
									SwitchSettingsItem(
										title = "Discord Rich Presence",
										subtitle = "Share the title, chapter or episode and cover through Discord. Private Space and adult titles are excluded.",
										checked = enabled,
										onCheckedChange = {
											enabled = it
											if (!it) processLifecycleScope.launch(Dispatchers.IO) { client.clear() }
										},
										enabled = available || enabled,
										icon = R.drawable.ic_discord, shape = pos.shape,
									)
								}
								item { pos ->
									InfoSettingsItem(
										title = "Discord on this device",
										subtitle = when {
											!client.isInstalled -> "Install Discord and sign in to share reading activity."
											!available -> "Update Discord to use Android Rich Presence."
											enabled && status == DiscordAppClient.Status.REJECTED -> "Discord rejected the request. See diagnostics for the retry time."
											enabled && status == DiscordAppClient.Status.CONNECTION -> "Connection interrupted. Yugen will retry while activity is active."
											enabled && status == DiscordAppClient.Status.ACKNOWLEDGED -> "Discord acknowledged the last update. Pausing playback clears the activity."
											enabled && status == DiscordAppClient.Status.SENT -> "Update sent. Discord hasn’t confirmed it yet."
											enabled -> "Read a chapter or play an episode to share activity."
											else -> "Sharing is off."
										},
										shape = pos.shape,
									)
								}
								item { pos ->
									ActionSettingsItem(
										title = "RPC diagnostics",
										subtitle = events.firstOrNull() ?: "No activity this session",
										shape = pos.shape,
										onClick = {
											com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
												.setTitle("RPC diagnostics")
												.setMessage("Recent events on this device, newest first. An acknowledgement confirms receipt by Discord, not visibility to friends.\n\n" +
													events.joinToString("\n").ifEmpty { "No activity this session" })
												.setPositiveButton(android.R.string.ok, null)
												.show()
										},
									)
								}
								if ((BuildConfig.DEBUG || BuildConfig.APPLICATION_ID.endsWith(".releasetest")) && enabled && available) {
									item { pos ->
										ActionSettingsItem(
											title = "Test text-only presence",
											subtitle = "Share “Testing Rich Presence” on Discord for 60 seconds without sharing a title.",
											shape = pos.shape,
											onClick = {
												val owner = Any()
												processLifecycleScope.launch(Dispatchers.IO) {
													try {
														val activity = JSONObject().put("name", "Yugen").put("type", 0)
															.put("details", "Testing Rich Presence")
														withTimeoutOrNull(60_000) { client.maintain(owner, activity) }
													} catch (e: android.os.RemoteException) {
														android.util.Log.w("YugenRPC", "Test disconnected")
													} finally {
														kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { client.clear(owner) }
														android.util.Log.d("YugenRPC", "Test finished")
													}
												}
											},
										)
									}
								}
							}
						}
					}
				}
			}
		}
}
