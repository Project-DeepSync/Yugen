package org.koitharu.kotatsu.main.ui

import android.animation.Animator
import android.animation.ObjectAnimator
import android.view.animation.AnimationUtils
import android.view.View
import android.view.ViewGroup
import androidx.core.view.doOnPreDraw
import androidx.fragment.app.Fragment
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.widgets.TopFrostDrawable
import org.koitharu.kotatsu.explore.ui.ExploreFragment
import org.koitharu.kotatsu.home.ui.HomeFragment

/** Home and Explore carry their live controls with the page. Only the shared app bar
 * sits outside the fragment animation. A bitmap overlay cannot render live glass. */
internal class TabHeaderMotion {
	private var running: Animator? = null
	private var generation = 0

	fun prepare(current: Fragment?, direction: Int): ((Fragment) -> Unit)? {
		val token = ++generation
		running?.end()
		running = null
		if (direction == 0) return null
		val page = current?.view ?: return null
		val container = page.parent as? ViewGroup ?: return null
		val host = container.parent as? ViewGroup ?: return null
		val oldTop = container.top
		return { incoming ->
			host.doOnPreDraw {
				if (generation != token || incoming.isHidden || !incoming.isAdded) return@doOnPreDraw
				if (current.isHidden && page.parent === container) {
					page.translationY = (oldTop - container.top).toFloat()
				}
				if (incoming is HomeFragment) {
					TopFrostDrawable.pump(host.resources.getInteger(R.integer.nav_tab_enter_duration).toLong())
					return@doOnPreDraw
				}
				if (incoming is ExploreFragment || container.top <= oldTop) return@doOnPreDraw
				val bar = host.findViewById<View>(R.id.appbar) ?: return@doOnPreDraw
				if (!bar.isShown) return@doOnPreDraw
				// Home exits immediately. Starting the shared bar at zero alpha
				// leaves a blank header until the incoming page fades in.
				val offset = direction * 8f * bar.resources.displayMetrics.density
				running = ObjectAnimator.ofFloat(bar, View.TRANSLATION_X, offset, 0f).apply {
					duration = 220L
					interpolator = AnimationUtils.loadInterpolator(bar.context, R.interpolator.nav_tab_enter)
					start()
				}
			}
		}
	}
}
