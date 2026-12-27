package org.koitharu.kotatsu.main.ui.protect

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
import org.acra.dialog.CrashReportDialog
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.ui.DefaultActivityLifecycleCallbacks
import org.koitharu.kotatsu.core.ui.util.ActivityRecreationHandle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppProtectHelper @Inject constructor(
	private val settings: AppSettings,
	private val recreationHandle: ActivityRecreationHandle,
) : DefaultActivityLifecycleCallbacks {

	private val _isUnlocked = MutableStateFlow(!settings.isAppProtectionEnabled)
	val isUnlockedFlow = _isUnlocked.asStateFlow()

	private var isUnlocked: Boolean
		get() = _isUnlocked.value
		set(value) {
			_isUnlocked.value = value
		}

	private var startedActivities = 0
	private var firstUnlock = true
	private val retired = java.util.WeakHashMap<Activity, Boolean>()
	private val windows = java.util.WeakHashMap<Activity, Boolean>()

	fun unlockSpace(lock: ProtectActivity, privateMode: Boolean) {
		val reset = firstUnlock || privateMode != settings.inPrivateSpace
		firstUnlock = false
		if (reset) {
			// Never expose the previous task or reuse its ViewModels after changing libraries.
			for (screen in windows.keys.toList()) {
				if (screen is ProtectActivity || screen.isDestroyed) continue
				retired[screen] = true
				screen.window.decorView.visibility = View.INVISIBLE
				screen.finish()
			}
			settings.inPrivateSpace = privateMode
		}
		unlock()
		if (reset) {
			lock.startActivity(Intent(lock, org.koitharu.kotatsu.main.ui.MainActivity::class.java)
				.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
		}
		lock.finish()
	}

	private var lastBackgroundAt = 0L
	/** True while a [ProtectActivity] is already in the foreground to prevent stacking. */
	private var isProtectScreenShowing = false
	/** The last resumed non-protect activity, used to re-assert the lock after a recreation. */
	private var resumedActivity: WeakReference<Activity>? = null

	override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
		windows[activity] = true
		if (!ensureProtectionAvailability(activity)) {
			return
		}
		if (!settings.isAppProtectionEnabled) {
			isUnlocked = true
			return
		}
		updateActivityVisibility(activity)
		if (!isUnlocked && activity !is CrashReportDialog) {
			showProtectScreen(activity)
		}
	}

	override fun onActivityStarted(activity: Activity) {
		if (!ensureProtectionAvailability(activity)) {
			return
		}
		if (activity is ProtectActivity || activity in retired) return
		// Skip lock-state evaluation entirely while a theme/colour recreation is in flight.
		// During recreation the activity briefly goes through stop→start, which would
		// otherwise look like an app-backgrounding event and falsely re-lock.
		if (recreationHandle.isRecreating || activity.isChangingConfigurations) {
			startedActivities++
			return
		}
		startedActivities++
		if (!settings.isAppProtectionEnabled) return
		if (startedActivities == 1 && lastBackgroundAt > 0L) {
			val elapsed = SystemClock.elapsedRealtime() - lastBackgroundAt
			if (settings.inPrivateSpace || elapsed >= settings.appProtectionTimeoutMillis) {
				isUnlocked = false
			}
		}
		updateActivityVisibility(activity)
		if (!isUnlocked && activity !is CrashReportDialog) {
			showProtectScreen(activity)
		}
	}

	override fun onActivityResumed(activity: Activity) {
		if (!ensureProtectionAvailability(activity)) {
			return
		}
		if (activity !is ProtectActivity && activity !is CrashReportDialog) {
			resumedActivity = WeakReference(activity)
		}
		updateActivityVisibility(activity)
	}

	override fun onActivityStopped(activity: Activity) {
		if (!ensureProtectionAvailability(activity)) {
			return
		}
		if (activity is ProtectActivity) return
		startedActivities = (startedActivities - 1).coerceAtLeast(0)
		if (!settings.isAppProtectionEnabled || activity in retired) return
		// Do not treat a programmatic recreation as going to background — the activity
		// is only stopping because it is being recreated in-place (theme/AMOLED change).
		if (recreationHandle.isRecreating || activity.isChangingConfigurations) {
			return
		}
		if (startedActivities == 0) {
			lastBackgroundAt = SystemClock.elapsedRealtime()
			if (settings.inPrivateSpace || settings.appProtectionTimeoutMillis == 0L) {
				isUnlocked = false
			}
		}
	}

	override fun onActivityDestroyed(activity: Activity) {
		if (activity is ProtectActivity) {
			// The protect screen was dismissed (unlock or cancel) — allow it to be shown again.
			isProtectScreenShowing = false
			// A recreation of the underlying activity (theme/edge-to-edge on cold start) can tear
			// down this overlay while the app is still locked and a normal activity is already back
			// in the foreground — the stale "showing" guard had suppressed the re-lock. Re-assert it
			// now so content is never left exposed. Skips itself if that activity is finishing
			// (e.g. Cancel → finishAffinity), so there is no relaunch loop.
			if (settings.isAppProtectionEnabled && !isUnlocked) {
				resumedActivity?.get()?.let { top ->
					updateActivityVisibility(top)
					showProtectScreen(top)
				}
			}
			return
		}
		if (activity in retired) return
		if (activity.isFinishing && activity.isTaskRoot && settings.isAppProtectionEnabled) {
			restoreLock()
		}
	}

	fun lockNow(activity: Activity) {
		if (!settings.isAppProtectionEnabled) return
		isUnlocked = false
		updateActivityVisibility(activity)
		showProtectScreen(activity)
	}

	fun unlock() {
		isUnlocked = true
		lastBackgroundAt = 0L
	}

	private fun restoreLock() {
		isUnlocked = !settings.isAppProtectionEnabled
	}

	private fun updateActivityVisibility(activity: Activity) {
		if (activity in retired) return
		if (settings.inPrivateSpace) activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
		if (activity is ProtectActivity || activity is CrashReportDialog) {
			return
		}
		if (!settings.isAppProtectionEnabled) {
			activity.window.decorView.visibility = View.VISIBLE
			return
		}
		activity.window.decorView.visibility = if (isUnlocked) View.VISIBLE else View.INVISIBLE
	}

	private fun showProtectScreen(activity: Activity) {
		if (activity is ProtectActivity || activity.isFinishing || activity.isDestroyed) {
			return
		}
		// Prevent stacking multiple ProtectActivity instances on top of each other.
		if (isProtectScreenShowing) {
			return
		}
		isProtectScreenShowing = true
		val intent = Intent(activity, ProtectActivity::class.java).apply {
			addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
		}
		activity.startActivity(intent)
		@Suppress("DEPRECATION")
		activity.overridePendingTransition(0, 0)
	}

	private fun ensureProtectionAvailability(activity: Activity): Boolean {
		if (!settings.isAppProtectionEnabled) {
			return true
		}
		// A custom PIN does not depend on biometric/credential hardware being set up.
		if (settings.isAppPasswordSet) {
			return true
		}
		val canAuthenticate = BiometricManager.from(activity)
			.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BIOMETRIC_SUCCESS
		if (canAuthenticate) {
			return true
		}
		settings.isAppProtectionEnabled = false
		isUnlocked = true
		startedActivities = 0
		lastBackgroundAt = 0L
		return false
	}
}
