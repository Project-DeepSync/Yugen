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
import kotlinx.coroutines.flow.firstOrNull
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
	val users: Map<ScrobblerService, ScrobblerUser> = emptyMap(),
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
				editProgress = { entry, chapter -> edit(entry) { it.pushProgress(entry, chapter) } },
			editEntry = { entry, status, rating -> edit(entry) { it.updateEntry(entry, status, rating) } },
			removeEntry = { title, entry ->
				val removed = edit(entry) { it.removeEntry(entry) }
				if (removed) {
					title.localId?.let { localId ->
						withContext(Dispatchers.Default) {
							runCatchingCancellable { db.getScrobblingDao().delete(entry.service.id, localId) }
						}
					}
					revision++
				}
				removed
			},
			edited = { revision++ },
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

	/** Runs one tracker write for [entry]; false (with a toast) when the tracker cannot or does not. */
	private suspend fun edit(
		entry: TrackerReadingEntry,
		write: suspend (org.koitharu.kotatsu.scrobbling.common.domain.Scrobbler) -> Boolean,
	): Boolean {
		val scrobbler = synchronizer.signedIn().firstOrNull { it.scrobblerService == entry.service }
		val done = scrobbler != null && withContext(Dispatchers.Default) {
			runCatchingCancellable { write(scrobbler) }.getOrDefault(false)
		}
		if (!done) {
			Toast.makeText(requireContext(), R.string.ds_track_failed, Toast.LENGTH_SHORT).show()
		}
		return done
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
			val user = runCatchingCancellable { tracker.user.firstOrNull() }.getOrNull()
			return LibraryPage(
				rows.filter(::visible).map { LibraryTitle(it, links[it.targetId]) },
				listOf(service),
				users = listOfNotNull(user).associateBy { it.service },
			)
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
		val users = active.mapNotNull { tracker ->
			runCatchingCancellable { tracker.user.firstOrNull() }.getOrNull()
		}.associateBy { it.service }
		return LibraryPage(titles, active.map { it.scrobblerService }, merged.unreachable, users)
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
