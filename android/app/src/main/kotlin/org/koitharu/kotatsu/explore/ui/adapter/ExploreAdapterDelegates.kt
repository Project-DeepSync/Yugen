package org.koitharu.kotatsu.explore.ui.adapter

import android.graphics.Outline
import android.graphics.RectF
import android.view.View
import android.view.ViewOutlineProvider
import androidx.core.content.ContextCompat
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.view.isVisible
import org.koitharu.kotatsu.core.ui.widgets.CarouselRecyclerView
import org.koitharu.kotatsu.core.ui.widgets.SafeCarouselLayoutManager
import com.google.android.material.badge.BadgeDrawable
import com.google.android.material.carousel.MultiBrowseCarouselStrategy
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.model.descriptionSuffix
import org.koitharu.kotatsu.core.model.getSummary
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isExternalSource
import org.koitharu.kotatsu.core.model.isNovelSource
import org.koitharu.kotatsu.core.ui.BaseListAdapter
import org.koitharu.kotatsu.core.ui.list.AdapterDelegateClickListenerAdapter
import org.koitharu.kotatsu.core.ui.list.OnListItemClickListener
import org.koitharu.kotatsu.core.util.ext.drawableStart
import org.koitharu.kotatsu.core.util.ext.setTooltipCompat
import org.koitharu.kotatsu.databinding.ItemExploreButtonsBinding
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import com.google.android.material.R as paletteR
import org.koitharu.kotatsu.databinding.ItemExploreSourceGridBinding
import org.koitharu.kotatsu.databinding.ItemExploreSourceListBinding
import org.koitharu.kotatsu.databinding.ItemMangaCarouselBinding
import org.koitharu.kotatsu.databinding.ItemRecommendationBinding
import org.koitharu.kotatsu.explore.ui.ExploreViewModel
import org.koitharu.kotatsu.explore.ui.model.ExploreButtons
import org.koitharu.kotatsu.explore.ui.model.MangaSourceItem
import org.koitharu.kotatsu.explore.ui.model.RecommendationsItem
import org.koitharu.kotatsu.list.ui.adapter.ListItemType
import org.koitharu.kotatsu.list.ui.adapter.bindBadge
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.list.ui.model.MangaListModel
import org.koitharu.kotatsu.mihon.model.MihonMangaSource
import org.koitharu.kotatsu.parsers.model.Manga
import kotlin.math.roundToInt
import org.koitharu.kotatsu.core.ui.widgets.applyConnectedActionShapes

fun exploreButtonsAD(
	clickListener: View.OnClickListener,
) = adapterDelegateViewBinding<ExploreButtons, ListModel, ItemExploreButtonsBinding>(
	{ layoutInflater, parent -> ItemExploreButtonsBinding.inflate(layoutInflater, parent, false) },
) {

	val density = context.resources.displayMetrics.density
	binding.root.setPadding(0, (10 * density).toInt(), 0, (8 * density).toInt())
	listOf(binding.buttonBookmarks, binding.buttonDownloads, binding.buttonLocal).forEach {
		it.styleSourceControl()
		it.cornerRadius = ((if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularLibrary) 4 else 18) * density).toInt()
		it.iconSize = (22 * density).toInt()
		it.setTypeface(it.typeface, android.graphics.Typeface.BOLD)
	}
	binding.buttonBookmarks.setOnClickListener(clickListener)
	binding.buttonDownloads.setOnClickListener(clickListener)
	binding.buttonLocal.setOnClickListener(clickListener)
	if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.joinedActions) {
		val row = androidx.compose.ui.platform.ComposeView(context)
		val buttons = listOf(binding.buttonLocal, binding.buttonBookmarks, binding.buttonDownloads)
		buttons.forEach { it.visibility = View.GONE }
		row.id = View.generateViewId()
		binding.root.addView(row, androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
			android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
		).apply { topToTop = 0; startToStart = 0; endToEnd = 0 })
		row.setContent {
			org.koitharu.kotatsu.settings.compose.DropSauceTheme {
				LibraryActions(
					isWide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600,
					local = { clickListener.onClick(buttons[0]) },
					bookmarks = { clickListener.onClick(buttons[1]) },
					downloads = { clickListener.onClick(buttons[2]) },
				)
			}
		}
	}
}

fun exploreRecommendationItemAD(
	itemClickListener: OnListItemClickListener<Manga>,
) = adapterDelegateViewBinding<RecommendationsItem, ListModel, ItemRecommendationBinding>(
	{ layoutInflater, parent -> ItemRecommendationBinding.inflate(layoutInflater, parent, false) },
) {

	binding.root.layoutParams.height = (182 * context.resources.displayMetrics.density).toInt()
	val adapter = binding.recyclerView.setUpMangaCarousel(compact = true, itemClickListener = itemClickListener)

	bind {
		// Still loading: fill the real carousel with blank tiles, so the skeleton has exactly the
		// loaded carousel's tile count, sizes and shapes.
		adapter.items = item.manga.ifEmpty { carouselSkeleton }
	}
}

/** Shared by Explore's suggestions and the details page's related titles, so both look the same. */
fun CarouselRecyclerView.setUpMangaCarousel(
	compact: Boolean = false,
	itemClickListener: OnListItemClickListener<Manga>,
): BaseListAdapter<ListModel> {
	val adapter = BaseListAdapter<ListModel>()
		.addDelegate(ListItemType.MANGA_CAROUSEL, recommendationCarouselItemAD(itemClickListener, compact))
		.addDelegate(ListItemType.STATE_LOADING, carouselSkeletonItemAD(compact))
	this.adapter = adapter
	layoutManager = SafeCarouselLayoutManager(MultiBrowseCarouselStrategy())
	return adapter
}

private fun recommendationCarouselItemAD(
	itemClickListener: OnListItemClickListener<Manga>,
	compact: Boolean,
) = adapterDelegateViewBinding<MangaListModel, ListModel, ItemMangaCarouselBinding>(
	{ layoutInflater, parent -> ItemMangaCarouselBinding.inflate(layoutInflater, parent, false) },
) {

	binding.root.setOnClickListener { v ->
		itemClickListener.onItemClick(item.toMangaWithOverride(), v)
	}
	binding.progressView.isVisible = false
	binding.badge.isVisible = false
	binding.clipCoverToMask(compact)

	bind {
		binding.textViewTitle.text = item.title
		// Same cache key as the library lists, so covers saved ahead of time (suggestions) are found.
		binding.imageViewCover.setImageAsync(item.coverUrl, item.manga)
	}
}

/** A blank suggestions tile shown while the carousel loads: the empty cover is the grey skeleton block. */
private fun carouselSkeletonItemAD(compact: Boolean) =
	adapterDelegateViewBinding<CarouselSkeletonItem, ListModel, ItemMangaCarouselBinding>(
		{ layoutInflater, parent -> ItemMangaCarouselBinding.inflate(layoutInflater, parent, false) },
	) {
		binding.progressView.isVisible = false
		binding.badge.isVisible = false
		binding.clipCoverToMask(compact)
	}

private data class CarouselSkeletonItem(val index: Int) : ListModel {
	override fun areItemsTheSame(other: ListModel) = other is CarouselSkeletonItem && other.index == index
}

private val carouselSkeleton = List(ExploreViewModel.SUGGESTIONS_COUNT, ::CarouselSkeletonItem)

// The carousel mask spans cover + title, so its bottom corners sit under the title and are square:
// once a tile narrows, the mask's straight sides cut the cover's rounded bottom corners off. Clip the
// cover to a rounded rect at the mask's current edges so all four of its corners stay rounded.
private fun ItemMangaCarouselBinding.clipCoverToMask(compact: Boolean) {
	if (compact) {
		val density = root.resources.displayMetrics.density
		root.layoutParams.width = (104 * density).toInt()
		(imageViewCover.parent as View).layoutParams.height = (136 * density).toInt()
	}
	val cover = imageViewCover
	val coverRadius = cover.shapeAppearanceModel.bottomLeftCornerSize.getCornerSize(RectF())
	var maskLeft = 0f
	var maskRight = Float.MAX_VALUE
	cover.clipToOutline = true
	cover.outlineProvider = object : ViewOutlineProvider() {
		override fun getOutline(view: View, outline: Outline) {
			outline.setRoundRect(
				maskLeft.roundToInt().coerceAtLeast(0),
				0,
				maskRight.roundToInt().coerceAtMost(view.width),
				view.height,
				coverRadius,
			)
		}
	}
	carouselItem.setOnMaskChangedListener { maskRect ->
		maskLeft = maskRect.left
		maskRight = maskRect.right
		cover.invalidateOutline()
	}
}


fun exploreSourceListItemAD(
	listener: OnListItemClickListener<MangaSourceItem>,
	actionListener: ExploreListEventListener,
) = adapterDelegateViewBinding<MangaSourceItem, ListModel, ItemExploreSourceListBinding>(
	{ layoutInflater, parent ->
		ItemExploreSourceListBinding.inflate(
			layoutInflater,
			parent,
			false,
		)
	},
	on = { item, _, _ -> item is MangaSourceItem && !item.isGrid },
) {

	AdapterDelegateClickListenerAdapter(this, listener).attach(itemView)
	binding.buttonWebsite.setOnClickListener { actionListener.onSourceWebsiteClick(item) }
	binding.buttonSettings.setOnClickListener { actionListener.onSourceSettingsClick(item) }
	binding.buttonWebsite.styleSourceControl()
	binding.buttonSettings.styleSourceControl()
	val getsu = org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularLibrary
	val density = context.resources.displayMetrics.density
	val outerCornerSize = if (getsu) 4f * density else context.resources.getDimensionPixelSize(R.dimen.extension_action_button_size) / 2f
	val innerCornerSize = (if (getsu) 2f else 6f) * density
	binding.textViewTitle.setTypeface(binding.textViewTitle.typeface, android.graphics.Typeface.BOLD)
	binding.textViewSubtitle.setTextColor(context.getThemeColor(paletteR.attr.colorOnSurfaceVariant))
	val iconPinned = ContextCompat.getDrawable(context, R.drawable.ic_pin_small)
	var updateBadge: BadgeDrawable? = null

	bind {
		binding.textViewTitle.text = item.source.getTitle(context)
		binding.textViewTitle.drawableStart = if (item.source.isPinned) iconPinned else null
		binding.textViewSubtitle.text = item.source.getSummary(context) +
			when (val src = item.source.mangaSource) {
				is MihonMangaSource -> src.contentWarning
				is org.koitharu.kotatsu.anime.AnimeMangaSource -> src.contentWarning
				else -> null
			}?.descriptionSuffix(context).orEmpty()
		updateBadge = binding.imageViewIcon.bindBadge(updateBadge, if (item.hasUpdate) "" else null)
		// Re-applied after layout too, like the Manage extensions rows: the group restyles its children
		binding.buttonGroupActions.applyConnectedActionShapes(outerCornerSize, innerCornerSize)
		binding.buttonGroupActions.post {
			binding.buttonGroupActions.applyConnectedActionShapes(outerCornerSize, innerCornerSize)
		}
		binding.imageViewIcon.applyExternalSourceStyle(item.source.mangaSource.isExternalSource())
		val inset = sourceIconInsetPx(
			binding.imageViewIcon.layoutParams.width,
			item.source.mangaSource.isNovelSource,
		)
		binding.imageViewIcon.setPadding(inset, inset, inset, inset)
		binding.imageViewIcon.setImageAsync(item.source)
	}
}

fun exploreSourceGridItemAD(
	listener: OnListItemClickListener<MangaSourceItem>,
) = adapterDelegateViewBinding<MangaSourceItem, ListModel, ItemExploreSourceGridBinding>(
	{ layoutInflater, parent ->
		ItemExploreSourceGridBinding.inflate(
			layoutInflater,
			parent,
			false,
		)
	},
	on = { item, _, _ -> item is MangaSourceItem && item.isGrid },
) {

	AdapterDelegateClickListenerAdapter(this, listener).attach(itemView)
	val iconPinned = ContextCompat.getDrawable(context, R.drawable.ic_pin_small)

	var updateBadge: BadgeDrawable? = null
	bind {
		updateBadge = binding.imageViewIcon.bindBadge(updateBadge, if (item.hasUpdate) "" else null)
		val title = item.source.getTitle(context)
		itemView.setTooltipCompat(
			buildSpannedString {
				bold {
					append(title)
				}
				appendLine()
				append(item.source.getSummary(context))
			},
		)
		binding.textViewTitle.text = title
		binding.textViewTitle.drawableStart = if (item.source.isPinned) iconPinned else null
		binding.imageViewIcon.applyExternalSourceStyle(item.source.mangaSource.isExternalSource())
		val inset = sourceIconInsetPx(
			binding.imageViewIcon.layoutParams.width,
			item.source.mangaSource.isNovelSource,
		)
		binding.imageViewIcon.setPadding(inset, inset, inset, inset)
		binding.imageViewIcon.setImageAsync(item.source)
	}
}

internal fun sourceIconInsetPx(iconSizePx: Int, isNovel: Boolean): Int =
	if (isNovel) iconSizePx / 10 else 0

private fun com.google.android.material.button.MaterialButton.styleSourceControl() {
	val surface = context.getThemeColor(paletteR.attr.colorSurface)
	val ink = context.getThemeColor(paletteR.attr.colorOnSurface)
	val getsu = org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularLibrary
	val accent = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
	val tint = if (androidx.core.graphics.ColorUtils.calculateContrast(accent, surface) >= 3.0) accent else ink
	val fill = androidx.core.graphics.ColorUtils.blendARGB(surface, tint, if (getsu) .13f else .09f)
	backgroundTintList = android.content.res.ColorStateList.valueOf(fill)
	strokeWidth = 0
	strokeColor = android.content.res.ColorStateList.valueOf(androidx.core.graphics.ColorUtils.setAlphaComponent(tint, if (getsu) 76 else 38))
	iconTint = android.content.res.ColorStateList.valueOf(tint)
	setTextColor(ink)
}
