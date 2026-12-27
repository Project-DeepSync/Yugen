package org.koitharu.kotatsu.scrobbling.common.ui

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.R as materialR
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import org.koitharu.kotatsu.databinding.DialogLibraryBinding
import org.koitharu.kotatsu.list.ui.size.DynamicItemSizeResolver
import org.koitharu.kotatsu.scrobbling.common.domain.Scrobbler
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import org.koitharu.kotatsu.scrobbling.common.domain.model.TrackerReadingEntry
import javax.inject.Inject

/**
 * Interactive AnymeX-inspired tracker list view showing one mode (Anime, Manga, Novel, or TV & Movies),
 * always-visible status chips with circular count badges, search pill, sort/export menu, and 3-column grid.
 */
@AndroidEntryPoint
class TrackerLibraryDialog : DialogFragment() {

	interface Host {
		fun onLibraryEntryClick(entry: TrackerReadingEntry, localMangaId: Long?)
	}

	@Inject
	lateinit var scrobblers: Set<@JvmSuppressWildcards Scrobbler>

	@Inject
	lateinit var db: MangaDatabase

	@Inject
	lateinit var settings: AppSettings

	@Inject
	lateinit var exporter: org.koitharu.kotatsu.scrobbling.common.domain.ExportTrackerLibrary

	private var binding: DialogLibraryBinding? = null
	private var entries: List<TrackerReadingEntry> = emptyList()
	private var links: Map<Long, Long> = emptyMap()
	private var status = DEFAULT_STATUS
	private var reverseTabs = false
	private var selectedGenre: String? = null
	private var sort = SORT_UPDATED
	private var query = ""
	private var anime = false
	private var novel = false
	private var tv = false
	private var loadJob: Job? = null
	private var adapter: LibraryCardAdapter<TrackerReadingEntry>? = null

	override fun getTheme(): Int = R.style.ThemeOverlay_Material3_Dialog_Fullscreen_Deepsync

	override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
		super.onCreateDialog(savedInstanceState).apply {
			window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
		}

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
		val b = DialogLibraryBinding.inflate(inflater, container, false)
		binding = b
		return b.root
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		val b = binding ?: return
		val service = ScrobblerService.values().firstOrNull { it.name == requireArguments().getString(ARG_SERVICE) }
		anime = savedInstanceState?.getBoolean(ARG_ANIME) ?: requireArguments().getBoolean(ARG_ANIME)
		novel = savedInstanceState?.getBoolean(ARG_NOVEL) ?: requireArguments().getBoolean(ARG_NOVEL)
		tv = savedInstanceState?.getBoolean(ARG_TV) ?: requireArguments().getBoolean(ARG_TV)
		query = savedInstanceState?.getString(STATE_QUERY).orEmpty()
		sort = savedInstanceState?.getInt(STATE_SORT) ?: SORT_UPDATED
		val scrobbler = scrobblers.firstOrNull { it.scrobblerService == service }
		if (service == null || scrobbler == null) {
			dismissAllowingStateLoss()
			return
		}

		// Subtle theme-tinted gradient backdrop matching AnymeX depth
		val primary = requireContext().getThemeColor(androidx.appcompat.R.attr.colorPrimary)
		val bg = requireContext().getThemeColor(android.R.attr.colorBackground)
		b.root.background = android.graphics.drawable.GradientDrawable(
			android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
			intArrayOf(
				androidx.core.graphics.ColorUtils.blendARGB(bg, primary, 0.22f),
				bg,
				androidx.core.graphics.ColorUtils.blendARGB(bg, primary, 0.14f),
			),
		)

		// Mode-locked header title
		b.textHeaderTitle.text = when {
			tv -> "TV List"
			anime -> "Anime List"
			novel -> "Novel List"
			else -> "Manga List"
		}
		b.textHeaderSubtitle.text = getString(service.titleResId)

		b.buttonClose.setOnClickListener { dismissAllowingStateLoss() }
		b.buttonSearchToggle.setOnClickListener {
			val show = !b.searchCard.isVisible
			b.searchCard.isVisible = show
			if (show) {
				b.editSearch.requestFocus()
			} else {
				b.editSearch.clearFocus()
			}
		}

		b.editSearch.hint = getString(R.string.ds_library_search, getString(service.titleResId))
		b.editSearch.setText(query)
		b.searchCard.isVisible = query.isNotEmpty()
		b.buttonClear.isVisible = query.isNotEmpty()
		b.buttonClear.setOnClickListener { b.editSearch.text = null }
		b.editSearch.doAfterTextChanged {
			query = it?.toString().orEmpty().trim()
			binding?.buttonClear?.isVisible = it?.isNotEmpty() == true
			renderChips()
			showStatus()
		}
		b.editSearch.setOnEditorActionListener { v, actionId, _ ->
			if (actionId == EditorInfo.IME_ACTION_SEARCH) {
				v.clearFocus()
				true
			} else {
				false
			}
		}

		// 3-column AnymeX-inspired grid
		b.list.layoutManager = GridLayoutManager(requireContext(), 3)
		val density = resources.displayMetrics.density
		val listBottom = b.list.paddingBottom + (24 * density).toInt()
		ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
			val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
			v.updatePadding(top = bars.top, left = bars.left, right = bars.right)
			b.list.updatePadding(bottom = listBottom + bars.bottom)
			insets
		}

		val cards = LibraryCardAdapter<TrackerReadingEntry>(
			sizeResolver = DynamicItemSizeResolver(resources, viewLifecycleOwner, settings, adjustWidth = false),
			useTrackerCard = true,
		) { entry ->
			(parentFragment as? Host)?.onLibraryEntryClick(entry, links[entry.targetId])
			dismissAllowingStateLoss()
		}
		adapter = cards
		b.list.adapter = cards

		b.buttonFilter.setOnClickListener { anchor ->
			showOverflowMenu(anchor, service)
		}
		b.buttonRetry.setOnClickListener { load(scrobbler, service) }

		renderChips()
		load(scrobbler, service)
	}

	private fun showOverflowMenu(anchor: View, service: ScrobblerService) {
		val menu = PopupMenu(requireContext(), anchor)
		menu.menu.add(0, 10, 0, "Random")
		menu.menu.add(0, 11, 1, if (selectedGenre == null) "Filter genres" else "Genre: $selectedGenre")
		menu.menu.add(0, 1, 2, "Sort: Recently updated").apply { isCheckable = true; isChecked = sort == SORT_UPDATED }
		menu.menu.add(0, 2, 3, "Sort: Title").apply { isCheckable = true; isChecked = sort == SORT_TITLE }
		menu.menu.add(0, 3, 4, "Sort: Rating").apply { isCheckable = true; isChecked = sort == SORT_RATING }
		menu.menu.add(0, 4, 5, "Sort: Progress").apply { isCheckable = true; isChecked = sort == SORT_PROGRESS }
		menu.menu.add(0, 12, 6, "Reverse tabs").apply { isCheckable = true; isChecked = reverseTabs }
		menu.menu.add(1, 5, 7, "Import / export")
		menu.setOnMenuItemClickListener { item ->
			when (item.itemId) {
				10 -> {
					val pool = entries.filter { matches(it, status) }.ifEmpty { entries }
					pool.randomOrNull()?.let { pick ->
						(parentFragment as? Host)?.onLibraryEntryClick(pick, links[pick.targetId])
						dismissAllowingStateLoss()
					}
					true
				}
				11 -> {
					val genres = entries.flatMap { it.terms }.distinct().sorted()
					if (genres.isNotEmpty()) {
						val choices = arrayOf("All genres") + genres.toTypedArray()
						androidx.appcompat.app.AlertDialog.Builder(requireContext())
							.setTitle("Filter genres")
							.setItems(choices) { _, idx ->
								selectedGenre = if (idx == 0) null else choices[idx]
								renderChips()
								showStatus()
							}
							.show()
					}
					true
				}
				12 -> { reverseTabs = !reverseTabs; renderChips(); true }
				1 -> { sort = SORT_UPDATED; showStatus(); true }
				2 -> { sort = SORT_TITLE; showStatus(); true }
				3 -> { sort = SORT_RATING; showStatus(); true }
				4 -> { sort = SORT_PROGRESS; showStatus(); true }
				5 -> {
					showLibraryExport(
						exporter,
						getString(service.titleResId),
						entries.map { listOf(it) },
						entries.filter { matches(it, status) }.map { listOf(it) },
					)
					true
				}
				else -> false
			}
		}
		menu.show()
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		outState.putBoolean(ARG_ANIME, anime)
		outState.putBoolean(ARG_NOVEL, novel)
		outState.putBoolean(ARG_TV, tv)
		outState.putString(STATE_QUERY, query)
		outState.putInt(STATE_SORT, sort)
	}

	private fun load(scrobbler: Scrobbler, service: ScrobblerService) {
		val b = binding ?: return
		loadJob?.cancel()
		b.progress.isVisible = true
		b.textEmpty.isVisible = false
		b.buttonRetry.isVisible = false
		adapter?.submitList(emptyList())
		loadJob = viewLifecycleOwner.lifecycleScope.launch {
			val result = runCatching {
				withContext(Dispatchers.Default) {
					val raw = if (tv) scrobbler.getTvLibrary() else scrobbler.getLibrary(anime)
					// Separate Manga and Novel strictly so they never mix.
					val modeFiltered = when {
						anime || tv -> raw
						novel -> raw.filter { it.isNovel }
						else -> raw.filterNot { it.isNovel }
					}
					modeFiltered.filter {
						org.koitharu.kotatsu.metadata.matchesHomeTerms(
							it.terms,
							settings.homeGenresInclude,
							settings.homeGenresExclude,
							settings.isNsfwContentDisabled || settings.isHomeHideNsfw,
							it.adult,
						)
					}
				}
			}
			val bb = binding ?: return@launch
			bb.progress.isVisible = false
			val loaded = result.getOrNull()
			if (loaded == null) {
				bb.textEmpty.text = "Couldn't load your ${getString(service.titleResId)} list."
				bb.textEmpty.isVisible = true
				bb.buttonRetry.isVisible = true
				return@launch
			}
			links = withContext(Dispatchers.Default) {
				runCatching { db.getScrobblingDao().observe(service.id).first().associate { it.targetId to it.mangaId } }
					.getOrDefault(emptyMap())
			}
			entries = loaded
			val unit = when {
				tv -> "Shows"
				anime -> "Anime"
				novel -> "Novels"
				else -> "Manga"
			}
			bb.textHeaderSubtitle.text = "${loaded.size} $unit · ${getString(service.titleResId)}"
			if (loaded.none { it.status == status }) {
				STATUSES.firstOrNull { (k, _) -> loaded.any { it.status == k } }?.let { (k, _) ->
					status = k
				}
			}
			renderChips()
			showStatus()
		}
	}

	private fun statusLabel(key: String): String = when (key) {
		"READING" -> if (anime || tv) "Watching" else "Reading"
		"COMPLETED" -> "Completed"
		"PLANNING" -> "Planning"
		"PAUSED" -> "Paused"
		"DROPPED" -> "Dropped"
		else -> key
	}

	private fun renderChips() {
		val b = binding ?: return
		val row = b.statusChipsRow
		val ctx = row.context
		val density = ctx.resources.displayMetrics.density
		fun px(dp: Int) = (dp * density).toInt()
		row.removeAllViews()

		val accentContainer = ctx.getThemeColor(materialR.attr.colorSecondaryContainer)
		val onAccentContainer = ctx.getThemeColor(materialR.attr.colorOnSecondaryContainer)
		val accent = ctx.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
		val onAccent = ctx.getThemeColor(materialR.attr.colorOnPrimary)
		val muted = ctx.getThemeColor(materialR.attr.colorOnSurfaceVariant)

		val orderedStatuses = if (reverseTabs) STATUSES.reversed() else STATUSES
		orderedStatuses.forEach { (key, _) ->
			val selected = key == status
			val count = entries.count { matches(it, key) }

			val chip = LinearLayout(ctx).apply {
				orientation = LinearLayout.HORIZONTAL
				gravity = Gravity.CENTER_VERTICAL
				setPadding(px(14), px(7), px(7), px(7))
				background = android.graphics.drawable.GradientDrawable().apply {
					shape = android.graphics.drawable.GradientDrawable.RECTANGLE
					cornerRadius = px(999).toFloat()
					setColor(if (selected) accentContainer else 0x55222230)
					setStroke(px(1), if (selected) androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 0x66) else 0x22FFFFFF)
				}
				isClickable = true
				isFocusable = true
				setOnClickListener {
					if (status != key) {
						status = key
						renderChips()
						showStatus()
					}
				}
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply { marginEnd = px(8) }
			}

			val label = TextView(ctx).apply {
				text = statusLabel(key).uppercase()
				textSize = 11.5f
				letterSpacing = 0.04f
				typeface = Typeface.DEFAULT_BOLD
				setTextColor(if (selected) onAccentContainer else muted)
			}

			val badge = TextView(ctx).apply {
				text = count.toString()
				textSize = 11f
				typeface = Typeface.DEFAULT_BOLD
				gravity = Gravity.CENTER
				minWidth = px(22)
				minimumHeight = px(22)
				setPadding(px(6), px(2), px(6), px(2))
				background = android.graphics.drawable.GradientDrawable().apply {
					shape = android.graphics.drawable.GradientDrawable.RECTANGLE
					cornerRadius = px(999).toFloat()
					setColor(if (selected) accent else 0x1FFFFFFF)
				}
				setTextColor(if (selected) onAccent else muted)
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				).apply { marginStart = px(7) }
			}

			chip.addView(label)
			chip.addView(badge)
			row.addView(chip)
		}
	}

	private fun matches(e: TrackerReadingEntry, key: String): Boolean {
		if (e.status != key) return false
		if (selectedGenre != null && e.terms.none { it.equals(selectedGenre, ignoreCase = true) }) return false
		if (query.isEmpty()) return true
		return e.title.contains(query, ignoreCase = true) || e.altTitles.any { it.contains(query, ignoreCase = true) }
	}

	private fun showStatus() {
		val b = binding ?: return
		b.filterDot.isVisible = sort != SORT_UPDATED
		val filtered = entries.filter { matches(it, status) }
		val sorted = when (sort) {
			SORT_TITLE -> filtered.sortedBy { it.title.lowercase() }
			SORT_RATING -> filtered.sortedByDescending { it.rating ?: -1f }
			SORT_PROGRESS -> filtered.sortedByDescending { it.chapter }
			else -> filtered.sortedByDescending { it.updatedAt }
		}
		val shown = sorted.map { e ->
			LibraryCard(
				payload = e,
				key = "${e.service.name}:${e.targetId}",
				title = e.title,
				coverUrl = e.coverUrl,
				progress = e.chapter,
				total = e.totalChapters,
				completed = e.status == "COMPLETED",
				rating = e.rating,
				isVisual = e.isAnime || e.isTvShow,
			)
		}
		adapter?.submitList(shown)
		if (shown.isEmpty() && !b.progress.isVisible && !b.buttonRetry.isVisible) {
			b.textEmpty.text = "Nothing here yet in ${statusLabel(status)}"
			b.textEmpty.isVisible = true
		} else if (shown.isNotEmpty()) {
			b.textEmpty.isVisible = false
		}
	}

	override fun onDestroyView() {
		loadJob?.cancel()
		adapter = null
		binding = null
		super.onDestroyView()
	}

	companion object {

		private const val TAG = "tracker_library"
		private const val ARG_SERVICE = "service"
		private const val ARG_ANIME = "anime"
		private const val ARG_NOVEL = "novel"
		private const val ARG_TV = "tv"
		private const val STATE_QUERY = "query"
		private const val STATE_SORT = "sort"
		private const val DEFAULT_STATUS = "READING"

		private const val SORT_UPDATED = 0
		private const val SORT_TITLE = 1
		private const val SORT_RATING = 2
		private const val SORT_PROGRESS = 3

		private val STATUSES = listOf(
			"READING" to R.string.ds_status_reading,
			"COMPLETED" to R.string.ds_status_completed,
			"PLANNING" to R.string.ds_status_planning,
			"PAUSED" to R.string.ds_status_paused,
			"DROPPED" to R.string.ds_status_dropped,
		)

		fun show(
			fm: FragmentManager,
			service: ScrobblerService,
			anime: Boolean = false,
			tv: Boolean = false,
			novel: Boolean = false,
		) {
			if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
			TrackerLibraryDialog().apply {
				arguments = Bundle().apply {
					putString(ARG_SERVICE, service.name)
					putBoolean(ARG_ANIME, anime)
					putBoolean(ARG_TV, tv)
					putBoolean(ARG_NOVEL, novel)
				}
			}.show(fm, TAG)
		}
	}
}
