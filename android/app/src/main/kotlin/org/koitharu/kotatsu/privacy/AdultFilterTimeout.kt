package org.koitharu.kotatsu.privacy

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.koitharu.kotatsu.core.model.ContentWarning
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.ui.DefaultActivityLifecycleCallbacks
import org.koitharu.kotatsu.core.ui.util.ActivityRecreationHandle

class AdultFilterTimeout(private val settings: AppSettings) : DefaultActivityLifecycleCallbacks {
	private val handler = Handler(Looper.getMainLooper())
	private var started = 0
	private var backgroundAt: Long? = null
	private val expire = Runnable {
		if (started == 0) disable()
	}

	init {
		// A new process has no foreground session to resume.
		if (settings.adultTimeout >= 0) disable()
	}

	private fun disable() {
		if (settings.contentFilter == ContentWarning.NSFW) settings.contentFilter = ContentWarning.MIXED
	}

	override fun onActivityStarted(activity: Activity) {
		if (started++ != 0) return
		handler.removeCallbacks(expire)
		val elapsed = backgroundAt?.let { SystemClock.elapsedRealtime() - it }
		if (elapsed != null && settings.adultTimeout in 0..elapsed) disable()
		backgroundAt = null
	}

	override fun onActivityStopped(activity: Activity) {
		started = (started - 1).coerceAtLeast(0)
		if (started != 0 || activity.isChangingConfigurations || ActivityRecreationHandle.isAnimatedRecreateInProgress) return
		val delay = settings.adultTimeout
		if (delay < 0) return
		backgroundAt = SystemClock.elapsedRealtime()
		if (activity.isFinishing || delay == 0L) disable() else handler.postDelayed(expire, delay)
	}
}
