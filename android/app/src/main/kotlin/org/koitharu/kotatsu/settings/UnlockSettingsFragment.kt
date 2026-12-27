package org.koitharu.kotatsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.settings.compose.*
import javax.inject.Inject
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import org.koitharu.kotatsu.core.prefs.AppProtectionTimeout
import org.koitharu.kotatsu.settings.protect.showProtectMethodDialog

@AndroidEntryPoint
class UnlockSettingsFragment : BaseComposeSettingsFragment(R.string.require_unlock) {
	@Inject lateinit var settings: AppSettings
	@Inject lateinit var spaces: org.koitharu.kotatsu.privacy.PrivateSpace
	@Inject lateinit var protection: org.koitharu.kotatsu.main.ui.protect.AppProtectHelper

	private var pendingProtectState: Boolean? = null

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
		ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				DropSauceTheme {
					val spacesEnabled by rememberBooleanPref(AppSettings.KEY_PRIVATE_SPACE, false)
					val lockEnabled by rememberBooleanPref(AppSettings.KEY_PROTECT_APP, false)
					var timeout by rememberStringPref(AppSettings.KEY_PROTECT_APP_TIMEOUT, AppProtectionTimeout.INSTANT.name)
					SettingsScaffold {
						item {
							SettingsGroup(title = "App lock") {
								item { pos ->
									SwitchSettingsItem(
										title = stringResource(R.string.require_unlock),
										subtitle = if (spacesEnabled) "Required by Private Space" else stringResource(R.string.require_unlock_summary),
										enabled = !spacesEnabled, checked = lockEnabled || spacesEnabled,
										onCheckedChange = ::onProtectToggle, icon = R.drawable.ic_lock, shape = pos.shape,
									)
								}
								item { pos ->
									org.koitharu.kotatsu.privacy.PrivateSpaceSettings(settings, spaces, spacesEnabled, pos.shape) {
										protection.lockNow(requireActivity())
									}
								}
								item { pos ->
									ListSettingsItem(
										title = if (spacesEnabled) "Lock normal space after" else stringResource(R.string.require_unlock_after),
										entries = AppProtectionTimeout.entries.map { getString(it.titleResId) },
										entryValues = AppProtectionTimeout.entries.map { it.name },
										selectedValue = timeout, onValueChange = { timeout = it },
										icon = R.drawable.ic_timer, shape = pos.shape, enabled = lockEnabled || spacesEnabled,
									)
								}
							}
						}
					}
				}
			}
		}

	override fun onDestroyView() {
		pendingProtectState = null
		super.onDestroyView()
	}

	private fun isAuthenticationSupported(): Boolean {
		val manager = context?.let { BiometricManager.from(it) } ?: return false
		return manager.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BIOMETRIC_SUCCESS
	}

	/**
	 * Entry point for the "Require unlock" switch. Turning it off clears any PIN and disables the
	 * lock; turning it on opens the M3E method chooser (device auth vs. custom PIN).
	 */
	private fun onProtectToggle(enable: Boolean) {
		if (!enable) {
			settings.isAppProtectionEnabled = false
			settings.clearAppPassword()
			return
		}
		showProtectMethodDialog(
			activity = requireActivity(),
			deviceAuthSupported = isAuthenticationSupported(),
			onSelectDevice = { startProtectionAuthentication(true) },
			onPinConfirmed = { pin ->
				settings.setAppPassword(pin)
				settings.isAppProtectionEnabled = true
			},
		)
	}

	private fun startProtectionAuthentication(requestedState: Boolean): Boolean {
		if (!isAuthenticationSupported() || !isAdded) return false
		val executor = context?.let { ContextCompat.getMainExecutor(it) } ?: return false
		pendingProtectState = requestedState
		val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
			override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
				val state = pendingProtectState ?: return
				// Device/biometric mode — make sure no stale PIN keeps this in PIN mode.
				settings.clearAppPassword()
				settings.isAppProtectionEnabled = state
				pendingProtectState = null
			}

			override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
				// keep current state on failure — read-back triggers Compose re-render via
				// the SharedPreferences listener.
				pendingProtectState = null
			}
		})
		val promptInfo = BiometricPrompt.PromptInfo.Builder()
			.setTitle(getString(R.string.app_name))
			.setSubtitle(getString(R.string.require_unlock))
			.setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
			.setConfirmationRequired(false)
			.build()
		prompt.authenticate(promptInfo)
		return true
	}
}
