package org.koitharu.kotatsu.core.ui.util

import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.RecyclerView
import org.koitharu.kotatsu.core.prefs.ListAnimStyle
import org.koitharu.kotatsu.core.prefs.UiPackRuntime

/**
 * Cards enter a list as it scrolls: Rise (fade and lift), Fade or Zoom (Settings > Plugins > Animation).
 * Registered once per activity (see BaseActivity); each RecyclerView in a fragment gets a child-attach listener.
 */
object ListEntrance : FragmentManager.FragmentLifecycleCallbacks() {

	override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: android.os.Bundle?) {
		// Reader pages are not list cards: moving or fading them breaks the seams between pages.
		if (f.activity is org.koitharu.kotatsu.reader.ui.ReaderActivity) return
		attachAll(v)
	}

	private fun attachAll(v: View) {
		if (v is RecyclerView) {
			if (v.getTag(TAG) == null) {
				v.setTag(TAG, true)
				v.addOnChildAttachStateChangeListener(Reveal(v))
			}
		} else if (v is ViewGroup) {
			for (i in 0 until v.childCount) attachAll(v.getChildAt(i))
		}
	}

	private class Reveal(private val rv: RecyclerView) : RecyclerView.OnChildAttachStateChangeListener {
		private val revealed = HashSet<Int>()

		override fun onChildViewAttachedToWindow(view: View) {
			if (!UiPackRuntime.listAnimations) return
			val pos = rv.getChildAdapterPosition(view)
			if (pos == RecyclerView.NO_POSITION || !revealed.add(pos)) return
			val d = view.resources.displayMetrics.density
			val order = (pos % 8)
			view.alpha = 0f
			when (UiPackRuntime.listAnimStyle) {
				ListAnimStyle.RISE -> view.translationY = 22 * d
				ListAnimStyle.ZOOM -> { view.scaleX = .86f; view.scaleY = .86f }
				ListAnimStyle.FADE -> Unit
			}
			view.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
				.setStartDelay(order * 28L).setDuration(260).setInterpolator(DecelerateInterpolator())
				.withEndAction { view.alpha = 1f; view.translationY = 0f; view.scaleX = 1f; view.scaleY = 1f }
				.start()
		}

		override fun onChildViewDetachedFromWindow(view: View) {
			view.animate().cancel()
			view.alpha = 1f; view.translationY = 0f; view.scaleX = 1f; view.scaleY = 1f
		}
	}

	private const val TAG = 0x7f0a_f00d
}
