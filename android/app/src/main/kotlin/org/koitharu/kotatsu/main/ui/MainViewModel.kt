package org.koitharu.kotatsu.main.ui

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import org.koitharu.kotatsu.core.exceptions.EmptyHistoryException
import org.koitharu.kotatsu.core.github.AppUpdateRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.observeAsFlow
import org.koitharu.kotatsu.core.prefs.observeAsStateFlow
import org.koitharu.kotatsu.core.ui.BaseViewModel
import org.koitharu.kotatsu.core.util.ext.MutableEventFlow
import org.koitharu.kotatsu.core.util.ext.call
import org.koitharu.kotatsu.extensions.install.ExtensionUpdateWorker
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.main.domain.ReadingResumeEnabledUseCase
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.core.model.isInMode
import org.koitharu.kotatsu.main.ui.nav.DockResume
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionStoreManager
import org.koitharu.kotatsu.tracker.domain.TrackingRepository
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
	private val historyRepository: HistoryRepository,
	@org.koitharu.kotatsu.privacy.ActiveLibrary private val db: org.koitharu.kotatsu.core.db.MangaDatabase,
	private val appUpdateRepository: AppUpdateRepository,
	trackingRepository: TrackingRepository,
	private val settings: AppSettings,
	readingResumeEnabledUseCase: ReadingResumeEnabledUseCase,
	private val extensionStoreManager: ExtensionStoreManager,
	private val extensionUpdateScheduler: ExtensionUpdateWorker.Scheduler,
) : BaseViewModel() {

	val hasExtensionUpdates: StateFlow<Boolean> = extensionStoreManager.hasUpdates.onEach { hasUpdates ->
		if (hasUpdates) {
			if (settings.isPrivateInstallEnabled) {
				extensionUpdateScheduler.startNow()
			} else if (
				settings.isShizukuInstallerEnabled &&
				settings.isAutoUpdateExtensionsEnabled
			) {
				extensionUpdateScheduler.startNow()
			}
		}
	}.flowOn(Dispatchers.IO)
		.stateIn(
			scope = viewModelScope + Dispatchers.IO,
			started = SharingStarted.WhileSubscribed(5000),
			initialValue = false
		)

	init {
		launchJob(Dispatchers.IO) {
			extensionStoreManager.initialize()
		}
	}

	val onOpenReader = MutableEventFlow<Manga>()
	val onOpenLastDetails = MutableEventFlow<Manga>()

	val isResumeEnabled = readingResumeEnabledUseCase()
		.withErrorHandling()
		.stateIn(
			scope = viewModelScope + Dispatchers.Default,
			started = SharingStarted.WhileSubscribed(5000),
			initialValue = false,
		)

	val appUpdate = appUpdateRepository.observeAvailableUpdate()

	// A negative counter renders as a plain dot (see MainNavigationDelegate.setCounter), which is what
	// the "dot instead of a count" preference asks for.
	val feedCounter = combine(
		trackingRepository.observeUnreadUpdatesCount(),
		settings.observeAsFlow(AppSettings.KEY_FEED_COUNTER_DOT) { isFeedCounterAsDot },
	) { counter, asDot ->
		if (asDot && counter > 0) -1 else counter
	}
		.withErrorHandling()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Lazily, 0)

	val isBottomNavPinned = settings.observeAsFlow(
		AppSettings.KEY_NAV_PINNED,
	) {
		isNavBarPinned
	}.flowOn(Dispatchers.Default)

	val isIncognitoModeEnabled = settings.observeAsStateFlow(
		scope = viewModelScope + Dispatchers.Default,
		key = AppSettings.KEY_INCOGNITO_MODE,
		valueProducer = { isIncognitoModeEnabled },
	)

	init {
		launchJob {
			appUpdateRepository.fetchUpdate()
		}
	}

	suspend fun resumeTitle(): org.koitharu.kotatsu.main.ui.nav.DockResume? = kotlinx.coroutines.withContext(Dispatchers.IO) {
		val mode = settings.homeMode
		val style = settings.continueStripStyle
		val kind = settings.streamingKind
		val recent = historyRepository.getList(0, 100).asSequence()
			.filter { it.source.isInMode(mode, kind) }.distinctBy { it.id }.take(if (style.custom) 3 else 1)
			.toList().map { resumeEntry(it, mode, style == org.koitharu.kotatsu.core.prefs.ContinueStyle.COMPACT) }
		recent.firstOrNull()?.copy(others = recent.drop(1))
	}

	private suspend fun resumeEntry(manga: Manga, mode: org.koitharu.kotatsu.home.ui.model.HomeMode, neighbors: Boolean): DockResume {
		val history = historyRepository.getOne(manga)
		val id = history?.chapterId ?: -1L
		val chapter = db.getChaptersDao().find(manga.id, id)
		val watching = mode == org.koitharu.kotatsu.home.ui.model.HomeMode.ANIME
		val saved = if (watching) settings.episodeArt(manga.id, id) else null
		val number = (chapter?.number ?: saved?.optDouble("number")?.toFloat())
			?.takeIf { it.isFinite() && it > 0 }?.toString()?.removeSuffix(".0")
		val progress = if (number != null) (if (watching) "Episode " else "Chapter ") + number
			else chapter?.title?.takeIf { it.isNotBlank() } ?: saved?.optString("name")?.takeIf { it.isNotBlank() }
				?: history?.percent?.takeIf { it in 0f..1f }?.let { "${(it * 100).toInt()}%" }
		val chapters = if (neighbors && chapter != null) db.getChaptersDao().findAll(manga.id)
			.filter { it.branch == chapter.branch } else emptyList()
		val index = chapters.indexOfFirst { it.chapterId == id }
		return DockResume(manga.title, progress, history?.percent?.takeIf { it in 0f..1f }, manga,
			chapters.getOrNull(index - 1)?.chapterId, if (index >= 0) chapters.getOrNull(index + 1)?.chapterId else null)
	}

	fun openLastReader() {
		launchLoadingJob(Dispatchers.Default) {
			val manga = historyRepository.getLastOrNull(settings.homeMode) ?: throw EmptyHistoryException()
			onOpenReader.call(manga)
		}
	}

	fun openLastDetails() {
		launchLoadingJob(Dispatchers.Default) {
			val manga = historyRepository.getLastOrNull(settings.homeMode) ?: throw EmptyHistoryException()
			onOpenLastDetails.call(manga)
		}
	}

	fun setIncognitoMode(isEnabled: Boolean) {
		settings.isIncognitoModeEnabled = isEnabled
	}
}
