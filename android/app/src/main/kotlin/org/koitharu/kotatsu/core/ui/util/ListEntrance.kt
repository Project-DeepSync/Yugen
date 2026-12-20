package org.koitharu.kotatsu.core.ui.util

import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.Animation
import android.view.animation.AnimationSet
import android.view.animation.AlphaAnimation
import android.view.animation.ScaleAnimation
import android.view.animation.TranslateAnimation
import androidx.recyclerview.widget.GridLayoutManager
import org.koitharu.kotatsu.core.util.ext.isAnimationsEnabled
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
		private val revealed = android.util.SparseBooleanArray()
		private val easing = DecelerateInterpolator()

		override fun onChildViewAttachedToWindow(view: View) {
			if (!UiPackRuntime.listAnimations || !view.context.isAnimationsEnabled) return
			val pos = rv.getChildAdapterPosition(view)
			if (pos == RecyclerView.NO_POSITION || revealed[pos] || view.animation != null) return
			revealed.put(pos, true)
			val grid = rv.layoutManager as? GridLayoutManager
			val row = pos / (grid?.spanCount ?: 1)
			// RecyclerView owns the translation and scale properties. A drawing animation cannot
			// strand an offset on a recycled holder when a diff or span change interrupts it.
			val animation = Entrance().apply {
				val custom = org.koitharu.kotatsu.core.prefs.Components.motion
				addAnimation(AlphaAnimation(custom?.alpha ?: 0f, 1f))
				val relative = Animation.RELATIVE_TO_SELF
				if (custom != null) {
					addAnimation(ScaleAnimation(custom.scale, 1f, custom.scale, 1f, relative, .5f, relative, .5f))
					if (rv.layoutManager !is androidx.recyclerview.widget.GridLayoutManager)
						addAnimation(android.view.animation.RotateAnimation(custom.rotation, 0f, relative, .5f, relative, .5f))
				} else when (UiPackRuntime.listAnimStyle) {
					ListAnimStyle.RISE -> if (grid == null) {
						addAnimation(TranslateAnimation(0f, 0f, 16 * view.resources.displayMetrics.density, 0f))
					} else {
						addAnimation(ScaleAnimation(.97f, 1f, .93f, 1f, relative, .5f, relative, 1f))
					}
					ListAnimStyle.ZOOM -> addAnimation(ScaleAnimation(.9f, 1f, .9f, 1f, relative, .5f, relative, .5f))
					ListAnimStyle.FADE -> Unit
				}
				duration = custom?.duration ?: 205L
				startOffset = (row % 5) * 16L
				interpolator = easing
			}
			view.startAnimation(animation)
		}

		override fun onChildViewDetachedFromWindow(view: View) {
			if (view.animation is Entrance) view.clearAnimation()
		}
	}

	private class Entrance : AnimationSet(true)

	private const val TAG = 0x7f0a_f00d
}
