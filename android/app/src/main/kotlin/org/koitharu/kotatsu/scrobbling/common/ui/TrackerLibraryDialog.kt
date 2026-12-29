package org.koitharu.kotatsu.scrobbling.common.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.model.isInMode
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.home.ui.model.HomeMode
import org.koitharu.kotatsu.home.ui.model.StreamingKind
import org.koitharu.kotatsu.metadata.MetadataOpener
import org.koitharu.kotatsu.metadata.matchesHomeTerms
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.common.domain.ExportTrackerLibrary
import org.koitharu.kotatsu.scrobbling.common.domain.TrackerSynchronizer
import org.koitharu.kotatsu.scrobbling.common.domain.model.*
import org.koitharu.kotatsu.settings.compose.DropSauceTheme
import javax.inject.Inject

internal data class LibraryTitle(
	val entry: TrackerReadingEntry,
	val localId: Long?,
	val group: List<TrackerReadingEntry> = listOf(entry),
	val summary: String? = null,
	val behind: Boolean = false,
)

internal data class LibraryPage(
	val titles: List<LibraryTitle>,
	val trackers: List<ScrobblerService> = emptyList(),
	val offline: List<ScrobblerService> = emptyList(),
)

@AndroidEntryPoint
class TrackerLibraryDialog : DialogFragment() {
	interface Host {
		fun onLibraryEntryClick(entry: TrackerReadingEntry, localMangaId: Long?)
	}

	@Inject lateinit var synchronizer: TrackerSynchronizer
	@Inject lateinit var db: MangaDatabase
	@Inject lateinit var settings: AppSettings
	@Inject lateinit var exporter: ExportTrackerLibrary
	@Inject lateinit var opener: MetadataOpener

	override fun getTheme() = R.style.ThemeOverlay_Material3_Dialog_Fullscreen_Deepsync

	override fun onStart() {
		super.onStart()
		dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
	}

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
		ComposeView(inflater.context).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				DropSauceTheme {
					androidx.compose.material3.Surface { Library() }
				}
			}
		}

	@Composable
	private fun Library() {
		val args = requireArguments()
		val service = args.getString("service")?.let(ScrobblerService::valueOf)
		val tv = args.getBoolean("tv")
		var movies by rememberSaveable { mutableStateOf(args.getBoolean("movies")) }
		var mode by rememberSaveable { mutableStateOf(HomeMode.valueOf(args.getString("mode")!!)) }
		var revision by remember { mutableIntStateOf(0) }
		var showResume by remember { mutableStateOf(settings.showTrackerResume) }
		var syncing by remember { mutableStateOf(false) }
		val scope = rememberCoroutineScope()
		val page by produceState<Result<LibraryPage>?>(null, mode, movies, revision) {
			value = null
			value = runCatchingCancellable { withContext(Dispatchers.Default) { load(service, mode, tv, movies) } }
		}
		TrackerLibraryScreen(
			page, service, mode, tv, movies, settings.screenGradientEnabled, showResume, syncing,
		setResume = { settings.showTrackerResume = it; showResume = it },
			onMovies = { movies = it }, onMode = { mode = it }, retry = { revision++ }, close = ::dismissAllowingStateLoss,
			open = ::openTitle,
			export = { name, all, shown -> showLibraryExport(exporter, name, all.map { it.group }, shown.map { it.group }) },
			sync = {
				if (!syncing) scope.launch {
					syncing = true
					try {
						val report = withContext(Dispatchers.Default) {
							runCatchingCancellable { synchronizer.synchronize(mode == HomeMode.ANIME, mode == HomeMode.NOVEL) }.getOrNull()
						}
						val message = when {
							report == null -> getString(R.string.ds_track_failed)
							report.notEnoughTrackers -> getString(R.string.ds_sync_need_two)
							report.failed > 0 -> getString(R.string.ds_sync_done_failed, report.failed)
							report.updated > 0 -> getString(R.string.ds_sync_done, report.updated)
							else -> getString(R.string.ds_sync_done_none)
						}
						Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
						revision++
					} finally {
						syncing = false
					}
				}
			},
		)
	}

	private suspend fun load(service: ScrobblerService?, mode: HomeMode, tv: Boolean, movies: Boolean): LibraryPage {
		val anime = mode == HomeMode.ANIME
		val active = synchronizer.libraryTrackers(anime)
		val include = settings.homeGenresInclude
		val exclude = settings.homeGenresExclude
		val safe = settings.isNsfwContentDisabled || settings.isHomeHideNsfw
		fun visible(e: TrackerReadingEntry) = e.isAnime == anime &&
			(if (anime) e.isTvShow == tv else e.isNovel == (mode == HomeMode.NOVEL)) &&
			matchesHomeTerms(e.terms, include, exclude, safe, e.adult)

		if (service != null) {
			val tracker = active.first { it.scrobblerService == service }
			val rows = if (tv) tracker.fetchTvLibrary(movies) else tracker.fetchLibrary(anime).getOrThrow()
			val links = db.getScrobblingDao().observe(service.id).first().associate { it.targetId to it.mangaId }
			return LibraryPage(rows.filter(::visible).map { LibraryTitle(it, links[it.targetId]) }, listOf(service))
		}
		val merged = synchronizer.loadLibrary(anime)
		val titles = merged.entries.mapNotNull { item ->
			val entry = item.asReadingEntry().copy(updatedAt = item.updatedAt, status = item.status)
			if (!visible(entry)) return@mapNotNull null
			val summary = (item.entries.keys + item.missingOn).sortedBy { it.priority() }.joinToString(" · ") {
				it.shortName + " " + (item.entries[it]?.chapter ?: "—")
			}
			LibraryTitle(entry, merged.localMangaId(item), item.entries.values.toList(), summary.takeIf { item.isOutOfSync || item.missingOn.isNotEmpty() }, item.isOutOfSync)
		}
		return LibraryPage(titles, active.map { it.scrobblerService }, merged.unreachable)
	}

	private fun openTitle(title: LibraryTitle, resume: Boolean) {
		val entry = title.entry
		viewLifecycleOwner.lifecycleScope.launch {
			val host = parentFragment as? Host
			val mode = when {
				entry.isAnime -> HomeMode.ANIME
				entry.isNovel -> HomeMode.NOVEL
				else -> HomeMode.MANGA
			}
			val kind = if (entry.isTvShow) StreamingKind.TV_MOVIES else StreamingKind.ANIME
			val local = if (resume || host == null) withContext(Dispatchers.Default) {
				title.localId?.let { opener.findStored(it) }?.takeIf { it.source.isInMode(mode, kind) }
					?: opener.findInLibrary(listOf(entry.title) + entry.altTitles, mode, kind)
			} else null
			when {
				local != null && resume -> router.openReader(local)
				local != null -> router.openDetails(local)
				host != null -> host.onLibraryEntryClick(entry, title.localId)
				else -> router.openSearch(entry.title)
			}
			dismissAllowingStateLoss()
		}
	}

	companion object {
		fun show(fm: FragmentManager, service: ScrobblerService?, anime: Boolean = false, tv: Boolean = false, novel: Boolean = false, movies: Boolean = false) {
			if (fm.isStateSaved || fm.findFragmentByTag("tracker_library") != null) return
			val mode = if (anime) HomeMode.ANIME else if (novel) HomeMode.NOVEL else HomeMode.MANGA
			TrackerLibraryDialog().apply {
				arguments = bundleOf("service" to service?.name, "mode" to mode.name, "tv" to tv, "movies" to movies)
			}.show(fm, "tracker_library")
		}
	}
}
