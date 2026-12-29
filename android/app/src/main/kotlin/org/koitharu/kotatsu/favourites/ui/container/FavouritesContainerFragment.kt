package org.koitharu.kotatsu.favourites.ui.container

import android.os.Bundle
import android.graphics.drawable.GradientDrawable
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import org.koitharu.kotatsu.list.ui.adapter.configureFilters
import org.koitharu.kotatsu.list.ui.model.QuickFilter
import org.koitharu.kotatsu.favourites.ui.list.FavouritesListFragment
import com.google.android.material.R as materialR
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewStub
import androidx.appcompat.view.ActionMode
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.doOnPreDraw
import androidx.core.view.updatePadding
import androidx.core.view.children
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.tabs.TabLayoutMediator
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.ui.BaseFragment
import org.koitharu.kotatsu.core.ui.util.ActionModeListener
import org.koitharu.kotatsu.core.ui.util.RecyclerViewOwner
import org.koitharu.kotatsu.core.ui.util.ReversibleActionObserver
import org.koitharu.kotatsu.core.util.ext.addMenuProvider
import org.koitharu.kotatsu.core.util.ext.centerContentOnDisplay
import org.koitharu.kotatsu.core.util.ext.findCurrentPagerFragment
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.core.util.ext.recyclerView
import org.koitharu.kotatsu.core.util.ext.setTabsEnabled
import org.koitharu.kotatsu.core.util.ext.setTextAndVisible
import org.koitharu.kotatsu.databinding.FragmentFavouritesContainerBinding
import org.koitharu.kotatsu.main.ui.owners.AppBarOwner
import org.koitharu.kotatsu.databinding.ItemEmptyStateBinding

@AndroidEntryPoint
class FavouritesContainerFragment : BaseFragment<FragmentFavouritesContainerBinding>(),
	ActionModeListener,
	RecyclerViewOwner,
	ViewStub.OnInflateListener,
	View.OnClickListener {

	private val viewModel: FavouritesContainerViewModel by viewModels()

	override val recyclerView: RecyclerView?
		get() = (findCurrentFragment() as? RecyclerViewOwner)?.recyclerView

	override fun onCreateViewBinding(
		inflater: LayoutInflater,
		container: ViewGroup?,
	) = FragmentFavouritesContainerBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: FragmentFavouritesContainerBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		val pagerAdapter = FavouritesContainerAdapter(this)
		binding.pager.adapter = pagerAdapter
		binding.pager.offscreenPageLimit = 1
		binding.pager.recyclerView?.isNestedScrollingEnabled = false
		TabLayoutMediator(
			binding.tabs,
			binding.pager,
			FavouritesTabConfigurationStrategy(pagerAdapter, viewModel, router),
		).attach()
		binding.tabs.apply {
			setBackgroundColor(android.graphics.Color.TRANSPARENT)
			setSelectedTabIndicator(null)
			setSelectedTabIndicatorColor(android.graphics.Color.TRANSPARENT)
			val inset = (10 * resources.displayMetrics.density).toInt()
			val strip = getChildAt(0) as? ViewGroup ?: return@apply
			strip.updatePadding(left = inset, right = inset)
			// Don't leave the rounded tip of a clipped category next to the filter button.
			// Fade only the portion entering/leaving the viewport, never a whole selected pill.
			val density = resources.displayMetrics.density
			setFadingEdgeLength((16 * density).toInt())
			isHorizontalFadingEdgeEnabled = true
			fun updateEdges() {
				val start = scrollX - strip.left
				val end = start + width
				for (tab in strip.children) {
					val visible = minOf(tab.right, end) - maxOf(tab.left, start)
					tab.alpha = ((visible / density - 14f) / 18f).coerceIn(0f, 1f)
				}
			}
			strip.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateEdges() }
			addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateEdges() }
			setOnScrollChangeListener { _, _, _, _, _ -> updateEdges() }
		}
		filtersExpanded = savedInstanceState?.getBoolean("filtersExpanded") ?: false
		binding.filterToggle.setOnClickListener {
			filtersExpanded = !filtersExpanded
			android.transition.TransitionManager.beginDelayedTransition(
				binding.categoryHeader, android.transition.AutoTransition().apply { duration = 100L },
			)
			updateFilters(binding)
		}
		binding.stubEmpty.setOnInflateListener(this)
		if (!isHidden) {
			attachTabsToAppBar()
		}
		actionModeDelegate.addListener(this)
		viewModel.categories.observe(viewLifecycleOwner, pagerAdapter)
		viewModel.isEmpty.observe(viewLifecycleOwner, ::onEmptyStateChanged)
		addMenuProvider(FavouritesContainerMenuProvider(router))
		viewModel.onActionDone.observeEvent(viewLifecycleOwner, ReversibleActionObserver(binding.pager))
	}

	private var filtersExpanded = false

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		outState.putBoolean("filtersExpanded", filtersExpanded)
	}

	internal fun bindFilters(page: FavouritesListFragment, row: QuickFilter?) {
		val binding = viewBinding ?: return
		binding.filterToggle.isVisible = row != null
		binding.filterActive.isVisible = row?.items?.any { it.isChecked } == true
		binding.quickFilters.configureFilters(page, libraryFilters = true)
		binding.quickFilters.chipsTags.setChips(row?.items.orEmpty())
		updateFilters(binding)
	}

	private fun updateFilters(binding: FragmentFavouritesContainerBinding) = with(binding) {
		val expanded = filtersExpanded && filterToggle.isVisible && filterToggle.isEnabled
		quickFilters.root.isVisible = expanded
		val ctx = filterToggle.context
		val primary = ctx.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
		val ink = ctx.getThemeColor(materialR.attr.colorOnSurface)
		filterToggle.isSelected = expanded
		filterIcon.background = null
		filterIcon.setColorFilter(if (expanded) primary else ink)
		filterActive.background = GradientDrawable().apply {
			shape = GradientDrawable.OVAL
			setColor(primary)
			setStroke(resources.displayMetrics.density.toInt(), ctx.getThemeColor(materialR.attr.colorSurface))
		}
	}

	private var entryAnimation: android.animation.ValueAnimator? = null

	// The category strip lives in the activity app bar, outside the pager. Move them as one unit.
	internal fun animateLibraryEntry(direction: Int) {
		val binding = viewBinding ?: return
		finishLibraryEntry()
		val distance = direction * 20f * resources.displayMetrics.density
		fun render(t: Float) {
			binding.categoryHeader.alpha = t
			binding.categoryHeader.translationX = distance * (1f - t)
			binding.root.alpha = t
			binding.root.translationX = distance * (1f - t)
		}
		val animator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
			duration = 315L
			interpolator = android.view.animation.PathInterpolator(.23f, 0f, .17f, 1f)
			addUpdateListener { render(it.animatedFraction) }
			addListener(object : android.animation.AnimatorListenerAdapter() {
				override fun onAnimationEnd(animation: android.animation.Animator) {
					render(1f)
					entryAnimation = null
				}
			})
		}
		entryAnimation = animator
		val deadline = android.os.SystemClock.uptimeMillis() + 160L
		fun revealWhenReady() {
			if (entryAnimation !== animator) return
			binding.root.doOnPreDraw {
				if (entryAnimation !== animator) return@doOnPreDraw
				render(0f)
				// Allow the first category to bind, but never hold up empty or slow libraries.
				if (!binding.pager.isVisible || (recyclerView?.childCount ?: 0) > 0 ||
					android.os.SystemClock.uptimeMillis() >= deadline) {
					animator.start()
				} else {
					binding.root.postOnAnimation { revealWhenReady() }
				}
			}
			binding.root.postInvalidateOnAnimation()
		}
		revealWhenReady()
	}

	private fun finishLibraryEntry() {
		entryAnimation?.end()
		entryAnimation = null
	}

	override fun onDestroyView() {
		finishLibraryEntry()
		detachTabsFromAppBar()
		actionModeDelegate.removeListener(this)
		super.onDestroyView()
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat = insets

	override fun onHiddenChanged(hidden: Boolean) {
		super.onHiddenChanged(hidden)
		if (hidden) finishLibraryEntry()
		if (!hidden) {
			// This tab is kept alive across bottom-nav switches, so its category lists would retain
			// their previous scroll. Reset every instantiated category page (the visible one plus any
			// cached offscreen pages) to the top whenever Favourites is reopened, matching the other tabs.
			for (page in childFragmentManager.fragments) {
				val recyclerView = (page as? RecyclerViewOwner)?.recyclerView ?: continue
				when (val lm = recyclerView.layoutManager) {
					is LinearLayoutManager -> lm.scrollToPositionWithOffset(0, 0)
					else -> recyclerView.scrollToPosition(0)
				}
			}
		}
	}

	override fun onActionModeStarted(mode: ActionMode) {
		viewBinding?.run {
			pager.isUserInputEnabled = false
			tabs.setTabsEnabled(false)
			filterToggle.isEnabled = false
			quickFilters.root.isGone = true
		}
	}

	override fun onActionModeFinished(mode: ActionMode) {
		viewBinding?.run {
			pager.isUserInputEnabled = true
			tabs.setTabsEnabled(true)
			filterToggle.isEnabled = true
			updateFilters(this)
		}
	}

	override fun onInflate(stub: ViewStub?, inflated: View) {
		val stubBinding = ItemEmptyStateBinding.bind(inflated)
		inflated.centerContentOnDisplay()
		stubBinding.icon.setImageAsync(R.drawable.ic_empty_favourites)
		stubBinding.textPrimary.setText(R.string.text_empty_holder_primary)
		stubBinding.textSecondary.setTextAndVisible(R.string.empty_favourite_categories)
		stubBinding.buttonRetry.setTextAndVisible(R.string.manage)
		stubBinding.buttonRetry.setOnClickListener(this)
	}

	override fun onClick(v: View) {
		when (v.id) {
			R.id.button_retry -> router.openFavoriteCategories()
		}
	}

	private fun onEmptyStateChanged(isEmpty: Boolean) {
		viewBinding?.run {
			pager.isGone = isEmpty
			categoryHeader.isGone = isEmpty
			stubEmpty.isVisible = isEmpty
		}
	}

	private fun findCurrentFragment(): Fragment? {
		return childFragmentManager.findCurrentPagerFragment(
			viewBinding?.pager ?: return null,
		)
	}

	// The category tabs live in the activity's AppBarLayout while this tab is visible, so they scroll
	// off-screen together with the search bar instead of being pinned above the (edge-to-edge) lists.
	// Called by MainActivity at bottom-nav commit time, not from onHiddenChanged: that callback is only
	// delivered after the tab-switch animation finishes, so the app bar would grow by the tab strip's
	// height a frame after the crossfade ended and visibly shove the list down.
	fun attachTabsToAppBar() {
		val tabs = viewBinding?.categoryHeader ?: return
		val appBar = (activity as? AppBarOwner)?.appBar ?: return
		if (tabs.parent === appBar) {
			return
		}
		(tabs.parent as? ViewGroup)?.removeView(tabs)
		appBar.addView(
			tabs,
			AppBarLayout.LayoutParams(
				AppBarLayout.LayoutParams.MATCH_PARENT,
				AppBarLayout.LayoutParams.WRAP_CONTENT,
			).apply {
				scrollFlags = AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL or
					AppBarLayout.LayoutParams.SCROLL_FLAG_ENTER_ALWAYS or
					AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
			},
		)
	}

	fun detachTabsFromAppBar() {
		val tabs = viewBinding?.categoryHeader ?: return
		val parent = tabs.parent as? ViewGroup ?: return
		if (parent !== viewBinding?.root) {
			parent.removeView(tabs)
		}
	}
}
