package org.koitharu.kotatsu.anime.player

import org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularPlayer
import androidx.activity.viewModels
import org.koitharu.kotatsu.scrobbling.discord.ui.PlayerPresenceViewModel
import android.app.PictureInPictureParams
import android.media.AudioManager
import android.os.Handler
import android.provider.Settings
import android.os.Looper
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.IntentCompat
import coil3.ImageLoader
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.fillMaxHeight
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import dagger.hilt.android.AndroidEntryPoint
import android.os.Build
import dagger.hilt.android.EntryPointAccessors
import org.koitharu.kotatsu.core.ui.BaseActivityEntryPoint
import org.koitharu.kotatsu.core.model.isTvMoviesSource
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.anime.AnimeEpisodeFilters
import org.koitharu.kotatsu.anime.AnimeEpisodeMeta
import org.koitharu.kotatsu.anime.AnimeMangaRepository
import org.koitharu.kotatsu.anime.AnimeStream
import org.koitharu.kotatsu.core.model.parcelable.ParcelableManga
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.mihon.compat.KotoInjektBridge
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.stats.data.StatsEntity
import org.koitharu.kotatsu.settings.compose.DropSauceTheme
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import javax.inject.Inject

private enum class PlayerDialog { NONE, SETTINGS, SPEED, SUBTITLES, AUDIO, QUALITY, EPISODES, STILL_WATCHING }

private class TrackOption(val label: String, val selected: Boolean, val onSelect: () -> Unit)

/**
 * Built-in anime player, in two layouts of one activity so playback never restarts when switching:
 *  - the YouTube-style watch page (portrait): a 16:9 video on top, details, notes and the episode list below.
 *    Opening it from the "N episodes" pill waits for an episode to be picked; Continue plays one straight away.
 *    Streams are resolved and auto-picked here (Settings > Player), falling back to the next server on failure.
 *  - fullscreen landscape: the controls as before. With Settings > Player > Direct landscape the watch page is
 *    skipped and episodes open here directly.
 * The VLC / "always open in VLC" hand-off still chooses its stream first (AnimeStreamPickerActivity).
 * Playback follows CloudStream's approach: media3 ExoPlayer fed by an OkHttp data source using the
 * extension's own client and headers, separate audio tracks merged in, external subtitles, decoder
 * fallback, generous retries. If the direct request fails it retries once through [AnimeStreamProxy]
 * (the same trick Zangetsu uses for Cloudflare-gated hosts) before showing an error.
 */
@AndroidEntryPoint
class AnimePlayerActivity : AppCompatActivity() {

	@Inject lateinit var repositoryFactory: MangaRepository.Factory
	@Inject lateinit var history: HistoryRepository
	@Inject lateinit var skipLinks: org.koitharu.kotatsu.scrobbling.anilist.data.AniListRepository
	@org.koitharu.kotatsu.privacy.ActiveLibrary @Inject lateinit var db: MangaDatabase
	@Inject lateinit var appSettings: AppSettings
	@Inject lateinit var downloadScheduler: org.koitharu.kotatsu.download.ui.worker.DownloadWorker.Scheduler

	// watch-time bookkeeping for the watching stats (one stats row per viewing session, like the reader does)
	private var watchSessionStart = 0L
	private var watchAccumulatedMs = 0L
	private var playingSinceRealtime = 0L
	private var watchedEpisodes = 0
	private val countedEpisodes = HashSet<Long>()
	@Inject lateinit var coil: ImageLoader
	@Inject lateinit var injektBridge: dagger.Lazy<KotoInjektBridge>

	private val presence by viewModels<PlayerPresenceViewModel>()
	private var player: ExoPlayer? = null
	private var bufferingTimeout: Job? = null
	private lateinit var playerView: PlayerView

	// ui state read by the Compose overlay
	private var isPlaying by mutableStateOf(false)
	private var isBuffering by mutableStateOf(true)
	private var position by mutableLongStateOf(0L)
	private var duration by mutableLongStateOf(0L)
	private var controlsVisible by mutableStateOf(true)
	private var locked by mutableStateOf(false)
	private var speed by mutableFloatStateOf(1f)
	private var resizeIdx by mutableIntStateOf(0)
	private var inPip by mutableStateOf(false)
	private var dialog by mutableStateOf(PlayerDialog.NONE)
	private var errorText by mutableStateOf<String?>(null)
	private var episodeTitle by mutableStateOf("")
	private var animeTitle by mutableStateOf("")
	private var episodeChip by mutableStateOf("")
	private var qualityChip by mutableStateOf("")
	private var tracks by mutableStateOf(Tracks.EMPTY)
	private var audioNote by mutableStateOf<String?>(null)

	/** Episode loaded or playing; -1 while the watch page waits for the user to pick one. */
	private var index by mutableIntStateOf(-1)
	private var streamIndex = 0
	private var triedProxy = false
	private var presetApplied = false

	/** "<stream>:<proxy>:<kind>" combinations already tried, so format fallbacks never loop. */
	private val attempts = mutableSetOf<String>()
	private var activeKind = StreamKind.PROGRESSIVE
	private var activeProxy = false
	private var resumeKey = ""

	// --- watch page state ---
	private var fullscreen by mutableStateOf(true)
	/** True when the portrait watch page exists for this launch; false for Direct landscape and the VLC hand-off. */
	private var watchEnabled = false
	private var waitingMode = false
	private var loadingEpisodes by mutableStateOf(false)
	private var pageError by mutableStateOf<String?>(null)
	private var pageManga by mutableStateOf<Manga?>(null)
	private var pageChapters by mutableStateOf<List<MangaChapter>>(emptyList())
	private var historyChapterId by mutableStateOf<Long?>(null)
	private var historyPercent by mutableFloatStateOf(0f)
	private var notes by mutableStateOf<List<AnimeNote>>(emptyList())
	private var audioPreset by mutableStateOf("sub")

	/**
	 * Sub / Dub chosen for this player session only, by picking a stream or an audio track. The saved preset
	 * (Settings, or the toggle on the watch page) is never touched; it applies again next time the player opens.
	 */
	private var tempPreset: String? = null

	/** The user chose this episode's stream, so the preset must not quietly swap it for another one. */
	private var userPickedStream = false

	private val activePreset: String
		get() = tempPreset ?: AnimePlaybackSession.audioPreset(this)

	private fun setTempPreset(preset: String?) {
		tempPreset = preset
		audioPreset = activePreset
	}
	private var horizontalPreview by mutableStateOf<Long?>(null)
	private var hideDelay = 4000L
	private var centerPause = true
	private var swipeSeek = false
	private var autoSkip = false
	private var subMode = "preset"
	private var subLang = "en"
	private var subLang2 = ""
	private var holdRate = 2f
	private var tapMs = 10000L
	private var temporarySpeed by mutableFloatStateOf(0f)
	private fun endHold() {
		if (temporarySpeed == 0f) return
		temporarySpeed = 0f
		player?.setPlaybackSpeed(speed)
	}
	private var skipSeconds = 85
	private var skipFiller = false
	private var stillAsk = 0
	private var showQualityBadge = true
	private var pendingNextIndex = -1
	private var countdown by mutableIntStateOf(0)
	private var leaving by mutableStateOf(false)
	private val leftSwipe by lazy { AnimePlayerPrefs.value(this,"swipe_left","light") }
	private val rightSwipe by lazy { AnimePlayerPrefs.value(this,"swipe_right","sound") }

	// --- swipe gestures (volume on the right half, brightness on the left half) ---
	private class Hud(val brightness: Boolean, val fraction: Float, val tick: Int)

	private var swipeGestures = true
	private val sensitivity by lazy { AnimePlayerPrefs.value(this,"gesture_scale","100").toFloatOrNull()?.times(.013f) ?: 1.3f }
	private var hud by mutableStateOf<Hud?>(null)
	private var hudTick = 0
	private var brightnessLevel = 0.5f
	private var volumeLevel = 0f
	private var gainDb by mutableIntStateOf(0)
	private var enhancer: android.media.audiofx.LoudnessEnhancer? = null

	private fun applyGain(session: Int) {
		enhancer?.release()
		enhancer = null
		if (gainDb == 0 || session <= 0) return
		try {
			val effect = android.media.audiofx.LoudnessEnhancer(session)
			enhancer = effect
			effect.setTargetGain(gainDb * 100)
			check(effect.setEnabled(true) == android.media.audiofx.AudioEffect.SUCCESS)
		} catch (_: RuntimeException) {
			enhancer?.release()
			enhancer = null
			gainDb = 0
			Toast.makeText(this, "Audio boost unavailable on this device", Toast.LENGTH_SHORT).show()
		}
	}

	// --- "Skip Opening" pill (AniSkip timestamps) ---
	private val singlePause by lazy { AnimePlayerPrefs.enabled(this,"single_pause",false) }
	private val promptOp by lazy { AnimePlayerPrefs.enabled(this,"skip_op",true) }
	private val promptEd by lazy { AnimePlayerPrefs.enabled(this,"skip_ed",true) }
	private val autoRecap by lazy { AnimePlayerPrefs.enabled(this,"skip_recap",autoSkip) }
	private val autoOp by lazy { AnimePlayerPrefs.enabled(this,"auto_op",autoSkip) }
	private val autoEd by lazy { AnimePlayerPrefs.enabled(this,"auto_ed",autoSkip) }
	private val showTime by lazy { AnimePlayerPrefs.enabled(this,"video_clock",true) }
	private val promptSide by lazy { AnimePlayerPrefs.value(this,"skip_side","end") }
	private var skipPrompt = true
	private var skipStamps by mutableStateOf<List<SkipStamp>>(emptyList())
	private var skipKey = ""
	private var skipJob: kotlinx.coroutines.Job? = null
	private var autoSkipped = -1L

	/** Settings > Player > Player style, read once per launch: one of [AnimePlayerPrefs.STYLE_VALUES]. */
	private var playerStyle = AnimePlayerPrefs.STYLE_YUGEN
	private var topBarActions = AnimePlayerPrefs.DEFAULT_TOP_ACTIONS
	private var bottomBarActions = AnimePlayerPrefs.DEFAULT_BOTTOM_ACTIONS

	/** What the Kototoro / Modern control layouts press; Yugen's own layout calls the same functions directly. */
	private val chromeActions by lazy {
		PlayerChromeActions(
			back = { handleBack() },
			togglePlay = { togglePlay() },
			seekTo = { player?.seekTo(it) },
			seekBy = { seekBy(it) },
			previous = { go(previousIndex()) },
			next = { go(nextIndex()) },
			subtitles = { dialog = PlayerDialog.SUBTITLES },
			audio = { dialog = PlayerDialog.AUDIO },
			quality = { dialog = PlayerDialog.QUALITY },
			more = { dialog = PlayerDialog.SETTINGS },
			speed = { dialog = PlayerDialog.SPEED },
			episodes = { dialog = PlayerDialog.EPISODES },
			aspect = { cycleResize() },
			lock = { locked = true },
			rotate = { toggleOrientation() },
			enterFullscreen = { setFullscreen(true, viaRotation = false) },
			exitFullscreen = { setFullscreen(false, viaRotation = false) },
		)
	}

	private fun buildChrome() = PlayerChrome(
		animeTitle = animeTitle,
		episodeTitle = episodeTitle,
		episodeChip = episodeChip,
		qualityChip = qualityChip,
		isPlaying = isPlaying,
		position = position,
		duration = duration,
		speed = speed,
		aspectLabel = RESIZE_LABELS[resizeIdx],
		hasPrevious = previousIndex() in chapters.indices,
		hasNext = nextIndex() in chapters.indices,
		canPickStream = AnimePlaybackSession.streams.size > 1,
		canExitFullscreen = watchEnabled,
		skipSeconds = skipSeconds, top = topBarActions, bottom = bottomBarActions,
	)

	/** Streams are resolved but auto-pick is off: waiting for the user to choose a server. */
	private var chooseServer by mutableStateOf(false)
	private var rememberPick by mutableStateOf(false)
	private var lastServerTitle: String? = null

	// auto-pick bookkeeping, per episode
	private var autoPicked = false
	private var autoOrder: List<Int> = emptyList()
	private val autoTried = mutableSetOf<Int>()
	private var pickJob: Job? = null
	private val handler = Handler(Looper.getMainLooper())

	override fun onCreate(savedInstanceState: Bundle?) {
		// Apply the user's chosen colour scheme (Dynamic / Monet / AMOLED / ...) like BaseActivity does. This
		// activity extends AppCompatActivity directly, so without this the Compose theme (and with it the
		// HQ chip, "+85 s" pill, seek bar and watch page accents) fell back to the stock blue palette.
		EntryPointAccessors.fromApplication<BaseActivityEntryPoint>(applicationContext).settings.let { settings ->
			setTheme(settings.colorScheme.styleResId)
			if (settings.isAmoledTheme) setTheme(R.style.ThemeOverlay_Kotatsu_Amoled)
            org.koitharu.kotatsu.core.prefs.UiPackRuntime.applyTheme(this, settings)
		}
		// Edge-to-edge: the video sits under a black status bar on the watch page, bars are hidden in fullscreen.
		enableEdgeToEdge(
			statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
			navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
		)
		super.onCreate(savedInstanceState)
		// Let the window extend into the camera cut-out. By default Android letterboxes landscape windows around
		// the notch, which left a black bar down one side and pushed the controls inwards.
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			window.attributes = window.attributes.apply {
				layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
					WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
				} else {
					WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
				}
			}
		}
		val parcel = IntentCompat.getParcelableExtra(intent, AppRouter.KEY_MANGA, ParcelableManga::class.java)
		val resolveHere = parcel != null
		if (!resolveHere && !AnimePlaybackSession.isActive) {
			finish()
			return
		}
		if (AnimePlayerPrefs.enabled(this,"keep_screen",true)) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
		waitingMode = resolveHere && intent.getBooleanExtra(EXTRA_WAITING, false)
		watchEnabled = resolveHere && !intent.getBooleanExtra(EXTRA_FULLSCREEN, false)
		fullscreen = !watchEnabled
		audioPreset = AnimePlaybackSession.audioPreset(this)
		holdRate = AnimePlayerPrefs.hold(this)
		tapMs = AnimePlayerPrefs.tap(this) * 1000L
		skipSeconds = AnimePlayerPrefs.skipSeconds(this)
		swipeGestures = AnimePlayerPrefs.isSwipeGestures(this)
		with(AnimePlayerPrefs) {
			gainDb = value(this@AnimePlayerActivity, KEY_VOLUME_BOOST, "0").toIntOrNull()?.coerceIn(0, 9) ?: 0
			speed = value(this@AnimePlayerActivity, KEY_START_SPEED, "1").toFloatOrNull()?.coerceIn(.5f, 3f) ?: 1f
			resizeIdx = value(this@AnimePlayerActivity, KEY_RESIZE, "0").toIntOrNull()?.coerceIn(0,2) ?: 0
			hideDelay = value(this@AnimePlayerActivity, KEY_HIDE_DELAY, "4").toLongOrNull()?.times(1000) ?: 4000L
			autoSkip = enabled(this@AnimePlayerActivity, KEY_AUTO_SKIP, false)
			centerPause = enabled(this@AnimePlayerActivity, KEY_CENTER, true)
			swipeSeek = enabled(this@AnimePlayerActivity, KEY_HORIZONTAL, false)
			subMode = value(this@AnimePlayerActivity, KEY_SUB_MODE, "preset")
			subLang = value(this@AnimePlayerActivity, KEY_SUB_LANG, "en")
			subLang2 = value(this@AnimePlayerActivity, KEY_SUB_LANG2, "")
			skipFiller = enabled(this@AnimePlayerActivity, KEY_SKIP_FILLER, false)
			stillAsk = value(this@AnimePlayerActivity, KEY_STILL_ASK, "0").toIntOrNull()?.coerceIn(0, 12) ?: 0
			showQualityBadge = enabled(this@AnimePlayerActivity, KEY_SHOW_QUALITY, true)
		}
		skipPrompt = AnimePlayerPrefs.isSkipPrompt(this)
		playerStyle = AnimePlayerPrefs.playerStyle(this)
		topBarActions = AnimePlayerPrefs.savedBar(this,playerStyle,true)
		bottomBarActions = AnimePlayerPrefs.savedBar(this,playerStyle,false)
		if (parcel != null) {
			// Opened with just a title: this screen loads the episodes and resolves the stream itself.
			val seed = parcel.manga
			AnimePlaybackSession.begin(seed, seed.chapters.orEmpty(), -1, emptyList(), 0)
			pageManga = seed
			pageChapters = seed.chapters.orEmpty()
			// Waiting for a pick: nothing is loading, so no spinner on top of the prompt.
			isBuffering = !waitingMode
		} else {
			// Hand-off from the stream chooser (VLC fallback): streams are already resolved, play straight away.
			index = AnimePlaybackSession.index
			streamIndex = AnimePlaybackSession.streamIndex
			if (AnimePlaybackSession.explicitPick) {
				// Picked by hand in the stream picker: that stream's Sub / Dub wins over the saved preset, for now
				AnimePlaybackSession.explicitPick = false
				userPickedStream = true
				AnimeStreamAutoPicker.explicitPresetOf(AnimePlaybackSession.streams.getOrNull(streamIndex))?.let { setTempPreset(it) }
			}
			pageManga = AnimePlaybackSession.manga
			pageChapters = AnimePlaybackSession.chapters
		}
		pageManga?.let { notes = AnimeNotes.load(this, it.id) }

		playerView = PlayerView(this).apply {
			resizeMode = RESIZE_MODES[resizeIdx]
			useController = false
			setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
			// Subtitles: font, size, colour, edge, box and position come from Settings > Player.
			subtitleView?.let { AnimePlayerPrefs.applySubtitleStyle(this@AnimePlayerActivity, it) }
			layoutParams = android.view.ViewGroup.LayoutParams(-1, -1)
		}
		setContent { DropSauceTheme { Root() } }
		onBackPressedDispatcher.addCallback(this) { handleBack() }

		if (fullscreen) {
			requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
			hideSystemBars()
		} else {
			requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER
			showSystemBars()
			// Launched while the phone is already held sideways: go straight to fullscreen like YouTube does.
			if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) setFullscreen(true, viaRotation = true)
		}
		if (resolveHere) loadEpisodes() else startEpisode(resolveStreams = false)

		lifecycleScope.launch {
			repeatOnLifecycle(Lifecycle.State.STARTED) {
				while (true) {
					player?.let {
						position = it.currentPosition
						duration = it.duration.takeIf { d -> d != C.TIME_UNSET && d > 0 } ?: 0L
						isPlaying = it.isPlaying
						if (!it.playWhenReady) endHold()
					}
					maybeLoadSkipStamps()
					delay(300)
				}
			}
		}
	}

	// --- swipe gestures & skip prompt -----------------------------------------------------------

	private fun currentBrightness(): Float {
		val windowValue = window.attributes.screenBrightness
		if (windowValue >= 0f) return windowValue
		return runCatching { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }
			.getOrDefault(0.5f).coerceIn(0.02f, 1f)
	}

	private fun syncVolume() {
		val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
		volumeLevel = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
	}

	private fun adjustBrightness(delta: Float) {
		brightnessLevel = (brightnessLevel + delta).coerceIn(0.02f, 1f)
		// Window brightness only affects this screen and resets when the player closes; no permission needed.
		window.attributes = window.attributes.apply { screenBrightness = brightnessLevel }
		hud = Hud(true, brightnessLevel, ++hudTick)
	}

	private fun adjustVolume(delta: Float) {
		val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
		val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
		volumeLevel = (volumeLevel + delta).coerceIn(0f, 1f)
		am.setStreamVolume(AudioManager.STREAM_MUSIC, (volumeLevel * max).roundToInt(), 0)
		hud = Hud(false, volumeLevel, ++hudTick)
	}

	/** Looks the opening / ending / recap up once per episode, as soon as the episode length is known. */
	private fun maybeLoadSkipStamps() {
		if ((!skipPrompt && !autoSkip) || duration <= 0L) return
		val anime = AnimePlaybackSession.manga ?: return
		val chapter = chapters.getOrNull(index) ?: return
		if (anime.source.isTvMoviesSource) return
		val key = "${anime.id}_${chapter.id}_${duration / 5000}"
		if (key == skipKey) return
		skipKey = key
		skipStamps = emptyList()
		skipJob?.cancel()
		val titles = listOf(anime.title) + anime.altTitles
		val length = duration
		skipJob = lifecycleScope.launch {
			val id = runCatching { skipLinks.linkedSkipId(anime.id) }.getOrNull()
			val episode = chapter.number.takeIf { it >= 1f } ?: Regex("""(?i)\b(?:episode|ep)[. ]*(\d+)""")
				.find(chapter.title.orEmpty())?.groupValues?.get(1)?.toFloatOrNull() ?: return@launch
			repeat(2) { pass ->
				if (pass > 0) delay(6000)
				if (skipKey != key) return@launch
				val found = AnimeSkipTimes.fetch(titles, episode, length, id)
				if (skipKey == key && found.isNotEmpty()) {
					skipStamps = found
					return@launch
				}
			}
		}
	}

	// --- episode / stream handling --------------------------------------------------------------

	private val manga get() = AnimePlaybackSession.manga!!
	private val chapters get() = AnimePlaybackSession.chapters

	private fun updateLabels() {
		val chapter = chapters.getOrNull(index) ?: return
		val label = AnimePlaybackSession.episodeLabel(chapter)
		animeTitle = manga.title
		episodeChip = label
		episodeTitle = chapter.title?.takeIf { it.isNotBlank() && it != label } ?: label
		val title = AnimePlaybackSession.streams.getOrNull(streamIndex)?.video?.videoTitle.orEmpty()
		qualityChip = Regex("""(\d{3,4})\s*p""", RegexOption.IGNORE_CASE).find(title)?.let { "${it.groupValues[1]}p" }
			?: title
	}

	/**
	 * Loads the episode list (and the full details for the watch page), then either waits for a pick or starts
	 * the requested / resume episode. getDetails is cached by the repository, so this is quick when the details
	 * page has just loaded the same title.
	 */
	private fun loadEpisodes() {
		val seed = pageManga ?: return
		loadingEpisodes = true
		pageError = null
		lifecycleScope.launch {
			runCatching {
				injektBridge.get().initialize()
				val repo = repositoryFactory.create(seed.source) as? AnimeMangaRepository ?: error("Not an anime source")
				val full = runCatching { repo.getDetails(seed) }.getOrNull() ?: seed
				val list = (full.chapters ?: seed.chapters).orEmpty()
				check(list.isNotEmpty()) { "This title has no episodes" }
				full to list
			}.onSuccess { (full, list) ->
				val snapshot = full.copy(chapters = list)
				AnimePlaybackSession.begin(snapshot, list, -1, emptyList(), 0)
				pageManga = snapshot
				pageChapters = list
				notes = AnimeNotes.load(this@AnimePlayerActivity, snapshot.id)
				val last = runCatching { history.getOne(snapshot) }.getOrNull()
				historyChapterId = last?.chapterId
				historyPercent = last?.percent ?: 0f
				loadingEpisodes = false
				if (waitingMode) return@onSuccess
				val wanted = intent.getLongExtra(EXTRA_CHAPTER_ID, -1L).takeIf { it != -1L } ?: last?.chapterId
				index = list.indexOfFirst { it.id == wanted }.takeIf { it >= 0 } ?: 0
				startEpisode(resolveStreams = true)
			}.onFailure {
				loadingEpisodes = false
				isBuffering = false
				pageError = it.message ?: it::class.java.simpleName
			}
		}
	}

	/** Loads [index] — re-resolving its streams when [resolveStreams] — and starts playback. */
	private fun startEpisode(resolveStreams: Boolean) {
		skipJob?.cancel()
		skipKey = ""
		skipStamps = emptyList()
		autoSkipped = -1L
		duration = 0L
		errorText = null
		triedProxy = false
		isBuffering = true
		chooseServer = false
		rememberPick = AnimePlaybackSession.rememberedServer(this, manga) != null
		updateLabels()
		if (!resolveStreams) {
			play()
			return
		}
		pickJob?.cancel()
		pickJob = lifecycleScope.launch {
			runCatching {
				injektBridge.get().initialize()
				val repo = repositoryFactory.create(manga.source) as AnimeMangaRepository
				repo.getStreams(chapters[index])
			}.onSuccess { list ->
				onStreamsResolved(list)
			}.onFailure {
				isBuffering = false
				errorText = "Could not load streams:\n${it.message ?: it::class.java.simpleName}"
			}
		}
	}

	/**
	 * Picks the stream for the episode just resolved. A remembered server wins, then (with auto-pick on, the
	 * default) the best match for the quality set in Settings > Player; with auto-pick off the server list opens.
	 * The server the previous episode used is preferred, so a whole season keeps the same one.
	 */
	private fun onStreamsResolved(list: List<AnimeStream>) {
		if (list.isEmpty()) {
			isBuffering = false
			errorText = "No playable streams for this episode."
			return
		}
		// What this episode's streams show about a dub lets the episode list hide it in Dub mode when it has none.
		AnimeStreamAutoPicker.dubAvailability(list)?.let { dub -> chapters.getOrNull(index)?.let { AnimeEpisodeMeta.dubSeen[it.id] = dub } }
		val saved = AnimePlaybackSession.rememberedServer(this, manga)
		// Sub / Dub also ranks streams: an explicit remembered server still wins, the previous episode's
		// server only stays first while it matches the preset (see AnimeStreamAutoPicker).
		val order = AnimeStreamAutoPicker.order(this, list, saved ?: lastServerTitle, preferStrict = saved != null, preset = activePreset)
		val rememberedHere = saved != null && list.any { it.video.videoTitle == saved }
		val automatic = rememberedHere || list.size == 1 || AnimePlayerPrefs.isAutoPick(this)
		streamIndex = order.first()
		AnimePlaybackSession.begin(manga, chapters, index, list, streamIndex)
		if (rememberedHere) {
			// "Remember server" is an explicit pick too: its audio wins over the preset
			userPickedStream = true
			AnimeStreamAutoPicker.explicitPresetOf(list[streamIndex])?.let { setTempPreset(it) }
		}
		if (automatic) {
			autoPicked = true
			autoOrder = order
			autoTried.clear()
			autoTried += streamIndex
			lastServerTitle = list[streamIndex].video.videoTitle
			updateLabels()
			play()
		} else {
			autoPicked = false
			updateLabels()
			isBuffering = false
			chooseServer = true
			dialog = PlayerDialog.QUALITY
		}
	}

	/** The picked server is dead: quietly move on to the next best one. False once every candidate was tried. */
	private fun tryNextAutoStream(): Boolean {
		if (!autoPicked) return false
		val next = autoOrder.firstOrNull { it !in autoTried } ?: return false
		autoTried += next
		streamIndex = next
		AnimePlaybackSession.streamIndex = next
		lastServerTitle = AnimePlaybackSession.streams.getOrNull(next)?.video?.videoTitle
		attempts.clear()
		triedProxy = false
		errorText = null
		isBuffering = true
		updateLabels()
		play()
		return true
	}

	/** Switches to episode [newIndex] (the episode list, previous / next, auto-play): saves progress, resolves again. */
	/**
	 * The episode before / after the playing one, skipping those the Sub / Dub choice hides from the list.
	 * Out of range (so not playable) when there is none.
	 */
	private fun previousIndex(): Int = neighbourIndex(-1)

	private fun nextIndex(): Int = neighbourIndex(1)

	private fun neighbourIndex(step: Int): Int {
		if (index !in chapters.indices) return index + step
		val visible = AnimeEpisodeFilters.visibleIndices(
			chapters.map { AnimeEpisodeFilters.audioOf(it) }, activePreset, index,
		)
		val direction = if (step < 0) -1 else 1
		var at = visible.indexOf(index) + direction
		while (at in visible.indices) {
			val candidate = visible[at]
			val title = chapters[candidate].title.orEmpty()
			val filler = Regex("(?i)\\b(filler|recap)\\b").containsMatchIn(title)
			if (!skipFiller || !filler) return candidate
			at += direction
		}
		return -1
	}

	private fun go(newIndex: Int) {
		countdown=0
		if (newIndex !in chapters.indices) return
		if (newIndex == index && errorText == null) return
		saveProgress()
		playJob?.cancel()
		pickJob?.cancel()
		releasePlayer()
		index = newIndex
		autoPicked = false
		userPickedStream = false
		// Streams belong to one episode: drop them so nothing can replay the previous episode's by mistake.
		AnimePlaybackSession.begin(manga, chapters, newIndex, emptyList(), 0)
		startEpisode(resolveStreams = true)
	}

	// --- playback -------------------------------------------------------------------------------

	private var playJob: Job? = null

	private fun attemptKey(stream: AnimeStream, proxy: Boolean, kind: StreamKind) =
		"${System.identityHashCode(stream)}:$proxy:$kind"

	/**
	 * @param forceKind skip the probe's verdict and treat the URL as this kind (format fallback after
	 * the player rejected the probed one).
	 */
	private fun play(useProxy: Boolean = false, forceKind: StreamKind? = null) {
		releasePlayer()
		val stream: AnimeStream = AnimePlaybackSession.streams.getOrNull(streamIndex) ?: return
		playJob?.cancel()
		playJob = lifecycleScope.launch {
			// Work out what the URL really is (HLS / DASH / file / web page) before ExoPlayer guesses.
			val base = stream.probe ?: AnimeStreamProbe.probe(stream).also { stream.probe = it }
			if (base.kind == StreamKind.ERROR && forceKind == null) {
				if (AnimePlayerPrefs.enabled(this@AnimePlayerActivity,"retry_server",true) && tryNextAutoStream()) return@launch
				isBuffering = false
				errorText = (base.note ?: "This stream can't be played") + "\nPick another server from HQ or the ⋮ menu."
				return@launch
			}
			val probe = if (forceKind != null) StreamProbe(forceKind, base.separateAudio) else base

			// Separate audio renditions need the same treatment: an extension-less HLS audio URL would
			// otherwise be parsed as a plain audio file and kill the whole merged source.
			val audioKinds = HashMap<String, StreamKind>()
			if (stream.video.audioTracks.isNotEmpty()) {
				val client = stream.client ?: Injekt.get<NetworkHelper>().client
				stream.video.audioTracks.forEach { t ->
					audioKinds[t.url] = AnimeStreamProbe.probeUrl(client, t.url, t.requestHeaders ?: stream.video.headers).kind
				}
			}

			attempts += attemptKey(stream, useProxy, probe.kind)
			activeKind = probe.kind
			activeProxy = useProxy
			startPlayback(stream, useProxy, probe, audioKinds)
		}
	}

	/** Other ways to read a stream the player could not parse as [kind]. */
	private fun alternativeKinds(kind: StreamKind): List<StreamKind> = when (kind) {
		StreamKind.PROGRESSIVE -> listOf(StreamKind.HLS)
		StreamKind.HLS, StreamKind.DASH -> listOf(StreamKind.PROGRESSIVE)
		StreamKind.ERROR -> emptyList()
	}

	private fun startPlayback(
		stream: AnimeStream,
		useProxy: Boolean,
		probe: StreamProbe,
		audioKinds: Map<String, StreamKind>,
	) {
		val video = stream.video
		val client: OkHttpClient = stream.client ?: Injekt.get<NetworkHelper>().client
		val headers = HashMap<String, String>()
		video.headers?.let { h -> for (i in 0 until h.size) headers[h.name(i)] = h.value(i) }

		fun route(url: String) = if (useProxy) AnimeStreamProxy.proxyUrl(client, url, headers) else url

		val dataSourceFactory: DataSource.Factory = if (useProxy) {
			DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
		} else {
			OkHttpDataSource.Factory(client)
				.setDefaultRequestProperties(headers.filterKeys { !it.equals("User-Agent", true) })
				.apply { headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.let { setUserAgent(it.value) } }
		}
		val extractors = DefaultExtractorsFactory().setTsExtractorFlags(
			DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
		)
		val sourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractors)
			.setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))

		val subs = video.subtitleTracks.map { t ->
			MediaItem.SubtitleConfiguration.Builder(Uri.parse(route(t.url)))
				.setMimeType(subtitleMime(t.url))
				.setLanguage(t.lang)
				.setLabel(t.lang)
				.build()
		}
		val mainItem = MediaItem.Builder()
			.setUri(route(video.videoUrl))
			.setMediaMetadata(MediaMetadata.Builder().setTitle("$animeTitle — $episodeChip").build())
			.setSubtitleConfigurations(subs)
			.apply {
				when (probe.kind) {
					StreamKind.HLS -> setMimeType(MimeTypes.APPLICATION_M3U8)
					StreamKind.DASH -> setMimeType(MimeTypes.APPLICATION_MPD)
					else -> Unit
				}
			}
			.build()
		var source: MediaSource = sourceFactory.createMediaSource(mainItem)
		// Extensions that serve audio separately (v16 `audioTracks`): merge each as its own track.
		val audioTracks = video.audioTracks.filter { audioKinds[it.url] != StreamKind.ERROR }
		if (audioTracks.isNotEmpty()) {
			val sources = mutableListOf<MediaSource>(source)
			audioTracks.forEach { track ->
				val audioHeaders = track.requestHeaders?.let { h -> h.names().associateWith { h[it].orEmpty() } }
				val audioFactory = if (audioHeaders == null || useProxy) sourceFactory else {
					DefaultMediaSourceFactory(OkHttpDataSource.Factory(client).setDefaultRequestProperties(audioHeaders), extractors)
						.setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))
				}
				val item = MediaItem.Builder()
					.setUri(if (useProxy && audioHeaders != null) AnimeStreamProxy.proxyUrl(client, track.url, audioHeaders) else route(track.url))
					.apply {
						val isM3u8Url = track.url.substringBefore('?').endsWith(".m3u8", true)
						when {
							isM3u8Url || audioKinds[track.url] == StreamKind.HLS -> setMimeType(MimeTypes.APPLICATION_M3U8)
							audioKinds[track.url] == StreamKind.DASH -> setMimeType(MimeTypes.APPLICATION_MPD)
							else -> Unit
						}
					}
					.build()
				sources.add(audioFactory.createMediaSource(item))
			}
			// Separate audio rarely matches the video's length to the millisecond, so adjust offsets and clip durations.
			// (MergingMediaSource.Builder only exists in media3 >= 1.8; we're on 1.7.1, so use the constructor.)
			source = MergingMediaSource(
				/* adjustPeriodTimeOffsets = */ true,
				/* clipDurations = */ true,
				*sources.toTypedArray(),
			)
		}

		// Hardware decoders first; the bundled FFmpeg decoders step in for AC3/E-AC3/DTS and friends.
		val renderers = NextRenderersFactory(this)
			.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
			.setEnableDecoderFallback(true)
		// Sub / Dub is set on the selector before prepare(), so the right audio and subtitles are chosen
		// straight away instead of starting on the default track and switching after the tracks load.
		val presetDub = activePreset == "dub"
		val trackSelector = DefaultTrackSelector(this).apply {
			setParameters(
				buildUponParameters()
					.setConstrainAudioChannelCountToDeviceCapabilities(AnimePlayerPrefs.enabled(this@AnimePlayerActivity, AnimePlayerPrefs.KEY_SURROUND, true))
					.setAllowAudioMixedMimeTypeAdaptiveness(true)
					.setPreferredAudioLanguages(*if (presetDub) arrayOf("en", "eng") else arrayOf("ja", "jpn"))
					.setPreferredTextLanguages(*listOf(subLang, subLang2).filter(String::isNotBlank).toTypedArray())
					.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subMode == "off" || (subMode == "preset" && presetDub)),
			)
		}
		val ahead = AnimePlayerPrefs.value(this, AnimePlayerPrefs.KEY_BUFFER, "50").toIntOrNull()?.coerceIn(15,120) ?: 50
		val back = AnimePlayerPrefs.value(this, AnimePlayerPrefs.KEY_BACK_BUFFER, "0").toIntOrNull()?.coerceIn(0,60) ?: 0
		val exo = ExoPlayer.Builder(this, renderers)
			.setLoadControl(androidx.media3.exoplayer.DefaultLoadControl.Builder()
				.setBufferDurationsMs(minOf(50, ahead) * 1000, ahead * 1000, 2500, 5000)
				.setBackBuffer(back * 1000, true).build())
			.setTrackSelector(trackSelector)
			.setSeekBackIncrementMs(tapMs)
			.setSeekForwardIncrementMs(tapMs)
			.build()
		exo.addListener(object : Player.Listener {
			override fun onAudioSessionIdChanged(audioSessionId: Int) = applyGain(audioSessionId)

			override fun onEvents(player: Player, events: Player.Events) {
				if (!events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED,
						Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
						Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_TIMELINE_CHANGED)) return
				bufferingTimeout?.cancel()
				val title = AnimePlaybackSession.manga
				when {
					player.isPlaying && title != null && episodeChip.isNotBlank() ->
						presence.rpc.watch(title, episodeChip, AnimePlaybackSession.incognito, AnimePlaybackSession.chapters.size,
							player.currentPosition, if (player.isCurrentMediaItemLive) -1L else player.duration, player.playbackParameters.speed)
					player.playWhenReady && player.playbackState == Player.STATE_BUFFERING -> {
						// Keep an existing activity through a short stall. Never publish before playback.
						bufferingTimeout = lifecycleScope.launch {
							delay(15_000)
							if (player === this@AnimePlayerActivity.player && !player.isPlaying) presence.rpc.clearRpc()
						}
					}
					else -> presence.rpc.clearRpc()
				}
			}

			override fun onIsPlayingChanged(playing: Boolean) {
				val now = android.os.SystemClock.elapsedRealtime()
				if (playing) {
					if (playingSinceRealtime == 0L) playingSinceRealtime = now
					if (watchSessionStart == 0L) watchSessionStart = System.currentTimeMillis()
				} else if (playingSinceRealtime != 0L) {
					watchAccumulatedMs += now - playingSinceRealtime
					playingSinceRealtime = 0L
				}
			}

			override fun onPlaybackStateChanged(state: Int) {
				isBuffering = state == Player.STATE_BUFFERING
				if (state == Player.STATE_ENDED && nextIndex() in chapters.indices && AnimePlayerPrefs.isAutoPlayNext(this@AnimePlayerActivity)) {
					val next = nextIndex()
					if (stillAsk > 0) saveProgress()
					if (stillAsk > 0 && watchedEpisodes > 0 && watchedEpisodes % stillAsk == 0) {
						pendingNextIndex = next
						dialog = PlayerDialog.STILL_WATCHING
					} else {
						val wait = AnimePlayerPrefs.value(this@AnimePlayerActivity,"next_wait","0").toIntOrNull() ?: 0
						if(wait>0) { pendingNextIndex=next; countdown=wait } else go(next)
					}
				}
			}

			override fun onTracksChanged(t: Tracks) {
				tracks = t
				val wasApplied = presetApplied
				if (!applyAudioPreset(t) && !wasApplied && !userPickedStream) {
					// Single-audio stream of the wrong kind: use a matching stream when this episode has one.
					// Posted: the player must not be released from inside its own listener callback.
					window.decorView.post { switchStreamForPreset(activePreset) }
					return
				}
				// Say so when audio exists but nothing playable is selected, instead of staying silent.
				val audio = t.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
				val playing = audio.any { g -> (0 until g.length).any { g.isTrackSelected(it) } }
				audioNote = if (audio.isNotEmpty() && !playing) {
					val codecs = audio.flatMap { g -> (0 until g.length).mapNotNull { g.getTrackFormat(it).sampleMimeType } }
						.distinct().joinToString()
					"No playable audio track ($codecs). Open Audio to pick another."
				} else {
					null
				}
			}

			override fun onPlayerError(error: PlaybackException) {
				val parseError = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
					error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
					error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
					error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
				// 1) The probe may have guessed the wrong format: try the other reading before giving up.
				if (parseError) {
					val alt = alternativeKinds(activeKind).firstOrNull { attemptKey(stream, activeProxy, it) !in attempts }
					if (alt != null) {
						play(useProxy = activeProxy, forceKind = alt)
						return
					}
				}
				// 2) Then retry everything through the header-aware loopback proxy.
				if (!triedProxy) {
					triedProxy = true
					Toast.makeText(this@AnimePlayerActivity, "Retrying through proxy…", Toast.LENGTH_SHORT).show()
					play(useProxy = true)
					return
				}
				if (AnimePlayerPrefs.enabled(this@AnimePlayerActivity,"retry_server",true) && tryNextAutoStream()) return
				val cause = generateSequence<Throwable>(error) { it.cause }.last()
				val server = stream.probe?.detail?.let { "\nServer replied: $it" }.orEmpty()
				errorText = if (parseError) {
					"Playback failed (${error.errorCodeName})\nThe player could not recognise the data this server sends " +
						"as video. Try another server, or Open externally.$server"
				} else {
					"Playback failed (${error.errorCodeName})\n${cause.message ?: cause::class.java.simpleName}$server"
				}
			}
		})
		exo.setMediaSource(source)
		resumeKey = "pos_" + manga.id + "_" + chapters[index].id
		val saved = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(resumeKey, 0L)
		if (saved > 5_000 && AnimePlayerPrefs.enabled(this,"resume_video",true)) exo.seekTo(saved)
		exo.setPlaybackSpeed(speed)
		exo.prepare()
		exo.playWhenReady = true
		playerView.player = exo
		player = exo
	}

	private fun subtitleMime(url: String): String {
		val u = url.substringBefore('?').lowercase()
		return when {
			u.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
			u.endsWith(".ass") || u.endsWith(".ssa") -> MimeTypes.TEXT_SSA
			else -> MimeTypes.TEXT_VTT
		}
	}

	/**
	 * Sub = Japanese audio with (English) subtitles on; Dub = English audio with subtitles off.
	 * Applied once per playback, when the tracks first show up; the Audio / Subtitles menus still
	 * override it afterwards. The track selector already prefers these languages (see startPlayback), so
	 * this only corrects what that missed and skips every change that would not alter the selection.
	 *
	 * @return true when the playing stream satisfies the preset: it has a matching audio track, or it is a
	 * single-audio stream whose own label (Sub / Dub) already says so. False means another stream may do better.
	 */
	private fun applyAudioPreset(t: Tracks): Boolean {
		if (presetApplied) return true
		val exo = player ?: return true
		val audio = t.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
		val text = t.groups.filter { it.type == C.TRACK_TYPE_TEXT }
		if (audio.isEmpty() && text.isEmpty()) return true
		presetApplied = true
		val presetName = activePreset
		val dub = presetName == "dub"
		val wanted = if (dub) listOf("en", "eng", "english") else listOf("ja", "jpn", "jp", "japanese")

		fun matches(f: androidx.media3.common.Format, langs: List<String>): Boolean {
			val lang = f.language?.lowercase()
			val label = f.label?.lowercase()
			return (lang != null && langs.any { lang == it || lang.startsWith("$it-") }) ||
				(label != null && langs.any { it.length > 2 && label.contains(it) })
		}

		fun find(groups: List<Tracks.Group>, langs: List<String>): Pair<Tracks.Group, Int>? {
			for (g in groups) for (i in 0 until g.length) {
				if (g.isTrackSupported(i) && matches(g.getTrackFormat(i), langs)) return g to i
			}
			return null
		}

		val params = exo.trackSelectionParameters.buildUpon()
		var changed = false
		val audioHit = listOf("audio_first","audio_second").map { AnimePlayerPrefs.value(this,it,"") }
			.filter(String::isNotBlank).firstNotNullOfOrNull { find(audio,listOf(it)) } ?: find(audio, wanted)
		if (audioHit != null && !audioHit.first.isTrackSelected(audioHit.second)) {
			params.setOverrideForType(TrackSelectionOverride(audioHit.first.mediaTrackGroup, audioHit.second))
			changed = true
		}
		val textDisabled = exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
		if (subMode == "off" || (subMode == "preset" && dub)) {
			if (!textDisabled) {
				params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
				changed = true
			}
		} else {
			val subs = listOf(subLang,subLang2).filter(String::isNotBlank).firstNotNullOfOrNull { find(text,if(it=="en") listOf("en","eng","english") else listOf(it)) } ?: text.firstNotNullOfOrNull { g ->
				(0 until g.length).firstOrNull { g.isTrackSupported(it) }?.let { g to it }
			}
			val subsOn = text.any { g -> (0 until g.length).any { g.isTrackSelected(it) } }
			if (subs != null && (textDisabled || !subsOn)) {
				params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
					.setOverrideForType(TrackSelectionOverride(subs.first.mediaTrackGroup, subs.second))
				changed = true
			}
		}
		if (changed) exo.trackSelectionParameters = params.build()

		if (audioHit != null) return true
		val stream = AnimePlaybackSession.streams.getOrNull(streamIndex) ?: return true
		// Scores only ever go down across switches (see switchStreamForPreset), so this cannot loop.
		return AnimeStreamAutoPicker.variantScore(stream, presetName) == 0
	}

	/**
	 * The preset changed (or the stream has no matching audio track): move to the best other stream that
	 * matches it, keeping the playback position. Quiet no-op when nothing matches better.
	 */
	private fun switchStreamForPreset(preset: String) {
		val streams = AnimePlaybackSession.streams
		val current = streams.getOrNull(streamIndex) ?: return
		val currentScore = AnimeStreamAutoPicker.variantScore(current, preset)
		if (currentScore == 0) return
		val order = AnimeStreamAutoPicker.order(this, streams, null, preset = preset)
		val best = order.firstOrNull { it != streamIndex && AnimeStreamAutoPicker.variantScore(streams[it], preset) < currentScore }
			?: return
		saveProgress()
		autoOrder = order
		autoTried.clear()
		autoTried += best
		streamIndex = best
		AnimePlaybackSession.streamIndex = best
		lastServerTitle = streams[best].video.videoTitle
		attempts.clear()
		triedProxy = false
		errorText = null
		isBuffering = true
		updateLabels()
		play()
	}

	private fun saveProgress() {
		if (AnimePlaybackSession.incognito) return
		val exo = player ?: return
		val pos = exo.currentPosition
		val dur = exo.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
		val finished = dur > 0 && pos > dur - 15_000
		getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(resumeKey, if (finished) 0L else pos).apply()
		val percent = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
		val chapter = chapters.getOrNull(index) ?: return
		appSettings.saveEpisodeArt(manga.id, chapter.id, chapter.title,
            org.koitharu.kotatsu.anime.AnimeEpisodeMeta.previews[chapter.id], dur, chapter.number)
        historyChapterId = chapter.id
        historyPercent = percent
		val snapshot = manga.copy(chapters = chapters)
		if (finished && countedEpisodes.add(chapter.id)) watchedEpisodes++
		val watchedMs = watchAccumulatedMs +
			if (playingSinceRealtime != 0L) android.os.SystemClock.elapsedRealtime() - playingSinceRealtime else 0L
		val stats = if (appSettings.isWatchStatsEnabled && watchSessionStart != 0L && watchedMs > 0L) {
			StatsEntity(snapshot.id, watchSessionStart, watchedMs, pages = 0, chapters = watchedEpisodes)
		} else {
			null
		}
		CoroutineScope(Dispatchers.IO + NonCancellable).launch {
			runCatching { history.addOrUpdate(snapshot, chapter.id, 0, 0, percent, force = false) }
			// After the history row exists: the stats table references it
			if (stats != null) runCatching { db.getStatsDao().upsert(stats) }
		}
	}

	private fun releasePlayer() {
		bufferingTimeout?.cancel()
		if (player != null) presence.rpc.clearRpc()
		endHold()
		presetApplied = false
		enhancer?.release()
		enhancer = null
		player?.release()
		player = null
		if (::playerView.isInitialized) playerView.player = null
		tracks = Tracks.EMPTY
		audioNote = null
	}

	// --- track selection ------------------------------------------------------------------------

	private fun trackOptions(type: Int): List<TrackOption> {
		val exo = player ?: return emptyList()
		val out = ArrayList<TrackOption>()
		val disabled = exo.trackSelectionParameters.disabledTrackTypes.contains(type)
		if (type == C.TRACK_TYPE_TEXT) {
			out += TrackOption("Off", disabled) {
				exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
					.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
			}
		}
		tracks.groups.filter { it.type == type }.forEach { g ->
			for (i in 0 until g.length) {
				if (!g.isTrackSupported(i)) continue
				val f = g.getTrackFormat(i)
				val label = f.label ?: f.language?.let { java.util.Locale.forLanguageTag(it).displayLanguage } ?: "Track ${out.size + 1}"
				out += TrackOption(label, g.isTrackSelected(i) && !disabled) {
					exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
						.setTrackTypeDisabled(type, false)
						.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
						.build()
					// Choosing the English / Japanese track is a temporary Dub / Sub too, so the next episode keeps it
					if (type == C.TRACK_TYPE_AUDIO) presetOfFormat(f)?.let { setTempPreset(it) }
				}
			}
		}
		return out
	}

	private fun presetOfFormat(f: androidx.media3.common.Format): String? {
		val lang = f.language?.lowercase()
		val label = f.label?.lowercase()
		return when {
			(lang != null && (lang == "en" || lang == "eng" || lang.startsWith("en-"))) || label?.contains("english") == true -> "dub"
			(lang != null && (lang == "ja" || lang == "jp" || lang == "jpn" || lang.startsWith("ja-"))) || label?.contains("japanese") == true -> "sub"
			else -> null
		}
	}

	/**
	 * The Audio menu: the audio tracks inside the playing stream, plus the Sub / Dub twin streams of it
	 * (many extensions list Sub and Dub as separate streams). Picking a twin switches the stream, keeping
	 * the position, so the audio is chosen here without opening the server list.
	 */
	private fun audioOptions(): List<TrackOption> {
		val out = ArrayList(trackOptions(C.TRACK_TYPE_AUDIO))
		val streams = AnimePlaybackSession.streams
		AnimeStreamAutoPicker.audioAlternatives(streams, streamIndex).forEach { alt ->
			val name = if (alt.variant == AnimeStreamAutoPicker.Variant.DUB) "English dub" else "Japanese sub"
			val title = streams[alt.index].video.videoTitle.takeIf { it.isNotBlank() }
			out += TrackOption(if (title != null) "$name · $title" else name, false) {
				switchStream(alt.index, fromAudio = true)
			}
		}
		return out
	}

	// --- compose overlay ------------------------------------------------------------------------

	/**
	 * One tree for both layouts so the PlayerView (and the playback) survive switching: the video box is
	 * 16:9 under the status bar on the watch page and fills the screen in fullscreen / PiP; the episode page
	 * only exists in the first case.
	 */
	@Composable
	private fun Root() {
		if(leaving) androidx.compose.material3.AlertDialog(
			onDismissRequest={leaving=false},title={Text("Leave playback?")},
			confirmButton={TextButton(onClick={finish()}){Text("Leave")}},
			dismissButton={TextButton(onClick={leaving=false}){Text("Stay")}})
		LaunchedEffect(countdown,isPlaying) {
			if(isPlaying) countdown=0
			else if(countdown>0) {
				delay(1000)
				if(countdown>0 && --countdown==0 && player?.playbackState==Player.STATE_ENDED &&
					lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) go(pendingNextIndex)
			}
		}
		val page = !fullscreen && !inPip
		val videoModifier = if (page) {
			Modifier.fillMaxWidth().statusBarsPadding().aspectRatio(16f / 9f)
		} else {
			Modifier.fillMaxSize()
		}
		val actions = remember {
			WatchPageActions(
				onSelectEpisode = { go(it) },
				onRetry = { loadEpisodes() },
				onAddNote = { addNote(it) },
				onDeleteNote = { deleteNote(it) },
				onAudioPreset = { changeAudioPreset(it) },
				onNoteClick = { jumpToNote(it) },
				onSpeed = { dialog = PlayerDialog.SPEED },
				onSubtitles = { dialog = PlayerDialog.SUBTITLES },
				onAudio = { dialog = PlayerDialog.AUDIO },
				onDownload = { downloadCurrentEpisode() },
				onDownloadEpisode = { downloadEpisodes(listOf(it)) },
			)
		}
		Box(Modifier.fillMaxSize().background(Color.Black)) {
			Column(Modifier.fillMaxSize()) {
				Box(videoModifier) {
					AndroidView(factory = { playerView }, modifier = Modifier.fillMaxSize())
					if (index < 0 && waitingMode) {
						pageManga?.let { WaitingOverlay(it, coil, Modifier.fillMaxSize()) }
					}
					Overlay(compact = page)
				}
				val shownManga = pageManga
				if (page && shownManga != null) {
					WatchPage(
						data = WatchPageData(
							buffering = isBuffering, failed = errorText != null,
							manga = shownManga,
							chapters = pageChapters,
							selectedIndex = index,
							isPlaying = isPlaying,
							historyChapterId = historyChapterId,
							historyPercent = historyPercent,
							loading = loadingEpisodes,
							error = pageError,
							noteTag = { if (index >= 0 && player != null) "${formatClock(position)} · $episodeChip" else "General anime note" },
							notes = notes,
							audioPreset = audioPreset,
							currentPositionSec = { (position / 1000L).toInt().coerceAtLeast(0) },
						),
						actions = actions,
						imageLoader = coil,
						modifier = Modifier.weight(1f),
					)
				}
			}
			// Dialogs sit above everything (not inside the small video box) so they are never clipped.
			if (dialog != PlayerDialog.NONE) DialogHost()
		}
	}

	@Composable
	private fun Overlay(compact: Boolean) {
		// Watch page, no episode yet: nothing to control, just a way back.
		if (compact && index < 0) {
			Box(Modifier.fillMaxSize()) {
				Box(Modifier.align(Alignment.TopStart).padding(4.dp)) {
					PlainIcon(R.drawable.ic_ap_back, "Back") { handleBack() }
				}
			}
			return
		}
		val shown = controlsVisible && !inPip
		LaunchedEffect(shown, isPlaying, dialog, locked, temporarySpeed) {
			if (shown && isPlaying && dialog == PlayerDialog.NONE && hideDelay > 0) {
				delay(hideDelay)
				controlsVisible = false
			}
		}
		Box(
			Modifier.fillMaxSize().pointerInput(locked, inPip, dialog, compact) {
				detectTapGestures(
					onPress = {
						try { tryAwaitRelease() } finally { endHold() }
					},
					onLongPress = if (holdRate == 0f || locked || inPip || dialog != PlayerDialog.NONE) null else { offset ->
						if (player?.isPlaying == true) {
							temporarySpeed = if (offset.x < size.width / 2f) .5f else holdRate
							player?.setPlaybackSpeed(temporarySpeed)
							if (AnimePlayerPrefs.enabled(this@AnimePlayerActivity,"hold_haptic",true)) window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
						}
					},
					onTap = { if(!locked && singlePause && it.x in size.width*.35f..size.width*.65f) togglePlay() else controlsVisible = !controlsVisible },
					onDoubleTap = { offset ->
						if (locked) return@detectTapGestures
						val p = player ?: return@detectTapGestures
						if (centerPause && offset.x in size.width * .35f..size.width * .65f) {
							togglePlay()
							return@detectTapGestures
						}
						val delta = if (offset.x < size.width / 2f) -tapMs else tapMs
						p.seekTo((p.currentPosition + delta).coerceIn(0L, if (p.duration > 0) p.duration else Long.MAX_VALUE))
					},
				)
			}.pointerInput(locked, compact, swipeSeek) {
				if (!swipeSeek || locked || inPip) return@pointerInput
				var target = 0L
				detectHorizontalDragGestures(
					onDragStart = { target = position },
					onHorizontalDrag = { change, dx ->
						change.consume()
						target = (target + (dx * 120000f / size.width).toLong()).coerceIn(0L, duration.coerceAtLeast(0L))
						horizontalPreview = target
					},
					onDragEnd = { if (duration > 0) player?.seekTo(target); horizontalPreview = null },
					onDragCancel = { horizontalPreview = null },
				)
			}.pointerInput(locked, compact) {
				// Right half: volume. Left half: brightness. Only in fullscreen, never while locked.
				if (!swipeGestures || compact || locked) return@pointerInput
				var rightSide = false
				var ignoreSwipe = false
				detectVerticalDragGestures(
					onDragStart = { offset ->
						val action = if(offset.x >= size.width/2f) rightSwipe else leftSwipe
						ignoreSwipe = action=="off"
						rightSide = action=="sound"
						if (rightSide) syncVolume() else brightnessLevel = currentBrightness()
					},
					onVerticalDrag = drag@{ change, dragAmount ->
						if(ignoreSwipe) return@drag
						change.consume()
						val delta = -dragAmount / size.height * sensitivity
						if (rightSide) adjustVolume(delta) else adjustBrightness(delta)
					},
				)
			},
		) {
			if(countdown>0) Row(Modifier.align(Alignment.Center).background(MaterialTheme.colorScheme.surface,MaterialTheme.shapes.large)) {
				TextButton(onClick={countdown=0}) { Text("Cancel") }
				TextButton(onClick={go(pendingNextIndex)}) { Text("Next episode in $countdown s") }
			}
			val loading = isBuffering && errorText == null && !chooseServer
			if (loading && !inPip) {
				Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally) {
					CircularProgressIndicator(Modifier.size(if(compact) 30.dp else 40.dp),color=MaterialTheme.colorScheme.primary,strokeWidth=3.dp)
					if (duration == 0L) Text("Loading video…",Modifier.padding(top=10.dp),color=MaterialTheme.colorScheme.onSurface,style=MaterialTheme.typography.labelMedium)
				}
				if(shown && !locked) Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().safeDrawingPadding()) {
					PlainIcon(R.drawable.ic_ap_back,"Back") { handleBack() }
					Spacer(Modifier.weight(1f))
					if(AnimePlaybackSession.streams.size>1) PlainIcon(R.drawable.ic_ap_aspect,"Change server") { dialog=PlayerDialog.QUALITY }
					PlainIcon(R.drawable.ic_ap_more,"More") { dialog=PlayerDialog.SETTINGS }
				}
			}
			AnimatedVisibility(
				shown && !locked && countdown==0 && !loading && !chooseServer && errorText == null,
				enter = fadeIn(spring(stiffness = 700f)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = 500f), initialScale = 0.96f),
				exit = fadeOut(spring(stiffness = 900f)) + scaleOut(spring(stiffness = 900f), targetScale = 0.98f),
			) {
				when (playerStyle) {
					AnimePlayerPrefs.STYLE_GETSU ->
						if (compact) CompactControls() else GetsuControls(buildChrome(), chromeActions)
					AnimePlayerPrefs.STYLE_KOTOTORO ->
						if (compact) KototoroCompactControls(buildChrome(), chromeActions) else KototoroControls(buildChrome(), chromeActions)

					AnimePlayerPrefs.STYLE_MODERN ->
						if (compact) ModernCompactControls(buildChrome(), chromeActions) else ModernControls(buildChrome(), chromeActions)

					else -> if (compact) CompactControls() else Controls()
				}
			}
			AnimatedVisibility(
				shown && locked,
				enter = fadeIn(spring(stiffness = 700f)) + scaleIn(spring(dampingRatio = 0.6f, stiffness = 500f), initialScale = 0.8f),
				exit = fadeOut(spring(stiffness = 900f)) + scaleOut(spring(stiffness = 900f), targetScale = 0.8f),
			) {
				Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
					RoundIcon(R.drawable.ic_ap_lock, "Unlock", Modifier.align(Alignment.CenterStart)) { locked = false }
				}
			}
			audioNote?.let {
				Text(
					it,
					color = MaterialTheme.colorScheme.onErrorContainer,
					fontSize = if (compact) 11.sp else 13.sp,
					modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)
						.clip(RoundedCornerShape(if (angularPlayer) 0.dp else 12.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 14.dp, vertical = 8.dp),
				)
			}
			hud?.let { h ->
				LaunchedEffect(h.tick) {
					delay(900)
					if (hud?.tick == h.tick) hud = null
				}
				GestureHudBar(h, Modifier.align(if (h.brightness) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 40.dp))
			}
			horizontalPreview?.let {
				Text(formatTime(it), color = MaterialTheme.colorScheme.onSurface, fontSize = 20.sp, modifier = Modifier.align(Alignment.Center)
					.background(MaterialTheme.colorScheme.surface.copy(alpha = .82f), RoundedCornerShape(if (angularPlayer) 4.dp else 22.dp)).padding(14.dp))
			}
			val segment = skipStamps.firstOrNull { position in it.startMs until it.endMs }
			val activeSkip = segment?.takeIf { (it.kind != SkipStamp.Kind.OPENING || promptOp) && (it.kind != SkipStamp.Kind.ENDING || promptEd) && skipPrompt && !locked && !inPip && dialog == PlayerDialog.NONE }
			LaunchedEffect(segment, isPlaying) {
				val automatic = when(segment?.kind) {
					SkipStamp.Kind.OPENING -> autoOp
					SkipStamp.Kind.ENDING -> autoEd
					SkipStamp.Kind.RECAP -> autoRecap
					else -> false
				}
				if (automatic && isPlaying && segment != null && autoSkipped != segment.startMs) {
					autoSkipped = segment.startMs
					player?.seekTo(segment.endMs)
				}
			}
			val toNext = activeSkip?.kind == SkipStamp.Kind.ENDING && nextIndex() in chapters.indices &&
				duration - activeSkip.endMs < 20_000L
			val label = if (toNext) "Next episode" else activeSkip?.kind?.label ?: "+$skipSeconds"
			androidx.compose.animation.AnimatedVisibility(
				visible = !loading && !chooseServer && errorText == null && (activeSkip != null || (shown && !locked && !compact && dialog == PlayerDialog.NONE)),
				modifier = Modifier.align(when(promptSide) { "start" -> Alignment.BottomStart; "center" -> Alignment.BottomCenter; else -> Alignment.BottomEnd })
					.then(if (compact) Modifier else Modifier.fullscreenInsets())
					.padding(end = if (compact) 12.dp else 6.dp, bottom = when {
						compact -> 44.dp
						playerStyle == AnimePlayerPrefs.STYLE_GETSU -> 96.dp
						else -> 86.dp
					}),
			) {
				val accent = MaterialTheme.colorScheme.primary
				val bg by androidx.compose.animation.animateColorAsState(
					if (activeSkip == null) MaterialTheme.colorScheme.surfaceContainerHigh else accent, label = "Skip color")
				Row(
					Modifier.clip(RoundedCornerShape(if (angularPlayer) 4.dp else 24.dp))
						.background(bg).clickable {
							when {
								toNext -> go(nextIndex())
								activeSkip != null -> player?.seekTo(activeSkip.endMs)
								else -> seekBy(skipSeconds * 1000L)
							}
						}.padding(horizontal = 15.dp, vertical = 9.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					val ink = if (activeSkip == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary
					androidx.compose.animation.AnimatedContent(targetState = label, label = "Skip label") {
						Text(it, color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
					}
					Spacer(Modifier.width(7.dp))
					Icon(painterResource(R.drawable.ic_ap_next), null, tint = ink, modifier = Modifier.size(18.dp))
				}
			}
			androidx.compose.animation.AnimatedVisibility(
				visible = temporarySpeed > 0f, modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp),
			) {
				Text(speedLabel(temporarySpeed), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier
					.background(MaterialTheme.colorScheme.surface.copy(alpha = .88f), RoundedCornerShape(if (angularPlayer) 3.dp else 24.dp))
					.padding(horizontal = 20.dp, vertical = 10.dp))
			}
			if (chooseServer && dialog == PlayerDialog.NONE && errorText == null) {
				TextButton(
					onClick = { dialog = PlayerDialog.QUALITY },
					modifier = Modifier.align(Alignment.Center),
				) { Text("Choose a server", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp) }
			}
			errorText?.let { ErrorCard(it, compact, Modifier.align(Alignment.Center)) }
		}
	}

	/** Vertical level bar shown while swiping: brightness on the left edge, volume on the right. */
	@Composable
	private fun GestureHudBar(h: Hud, modifier: Modifier) {
		val colors = MaterialTheme.colorScheme
		Column(
			modifier.clip(RoundedCornerShape(if (angularPlayer) 0.dp else 24.dp)).background(colors.surfaceContainerHigh.copy(alpha = .92f)).padding(vertical = 14.dp, horizontal = 12.dp),
			horizontalAlignment = Alignment.CenterHorizontally,
		) {
			Text("${(h.fraction * 100).roundToInt()}%", color = colors.onSurface, fontSize = 12.sp)
			Spacer(Modifier.height(8.dp))
			Box(Modifier.width(6.dp).height(110.dp).clip(RoundedCornerShape(if (angularPlayer) 0.dp else 3.dp)).background(colors.onSurface.copy(alpha = .28f))) {
				Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(h.fraction.coerceIn(0.001f, 1f)).background(colors.primary))
			}
			Spacer(Modifier.height(8.dp))
			Icon(
				painterResource(if (h.brightness) R.drawable.ic_ap_brightness else R.drawable.ic_ap_volume),
				if (h.brightness) "Brightness" else "Volume",
				tint = colors.onSurface,
				modifier = Modifier.size(22.dp),
			)
		}
	}

	/** Controls of the 16:9 video on the watch page: close, subtitles, more; transport; seek bar and fullscreen. */
	@Composable
	private fun CompactControls() {
		Box(Modifier.fillMaxSize()) {
			Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
				PlainIcon(R.drawable.ic_ap_back, "Back") { handleBack() }
				Spacer(Modifier.weight(1f))
				if (showQualityBadge && qualityChip.isNotBlank()) Text(qualityChip, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
				PlainIcon(R.drawable.ic_ap_subtitles, "Subtitles") { dialog = PlayerDialog.SUBTITLES }
				PlainIcon(R.drawable.ic_ap_more, "More") { dialog = PlayerDialog.SETTINGS }
			}
			Row(
				Modifier.align(Alignment.Center),
				horizontalArrangement = Arrangement.spacedBy(28.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				PlainIcon(R.drawable.ic_ap_prev, "Previous episode", size = 48.dp, iconSize = 30.dp, enabled = previousIndex() in chapters.indices) { go(previousIndex()) }
				PlainIcon(
					if (isPlaying) R.drawable.ic_ap_pause else R.drawable.ic_ap_play,
					if (isPlaying) "Pause" else "Play",
					size = 60.dp, iconSize = 42.dp,
				) { togglePlay() }
				PlainIcon(
					R.drawable.ic_ap_next, "Next episode", size = 48.dp, iconSize = 30.dp, enabled = nextIndex() in chapters.indices,
				) { go(nextIndex()) }
			}
			Row(
				Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 8.dp, end = 0.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(formatTime(position), color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
				SeekBar(Modifier.weight(1f).padding(horizontal = 6.dp))
				Text(formatTime(duration), color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
				PlainIcon(R.drawable.ic_ap_fullscreen, "Fullscreen", size = 44.dp, iconSize = 22.dp) { setFullscreen(true, viaRotation = false) }
			}
		}
	}

	@Composable
	private fun Controls() {
		val colors = MaterialTheme.colorScheme
		Box(Modifier.fillMaxSize()) {
			Column(Modifier.fillMaxSize().fullscreenInsets().padding(vertical = 4.dp)) {
				Row(verticalAlignment = Alignment.CenterVertically) {
					val hasTitle = "title" in topBarActions
					topBarActions.forEachIndexed { slot, action ->
						if (!hasTitle && slot == (if (topBarActions.firstOrNull()=="back") 1 else 0)) Spacer(Modifier.weight(1f))
						when (action) {
							"back" -> PlainIcon(R.drawable.ic_ap_back, "Back") { handleBack() }
							"title" -> {
							Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
								Text(animeTitle, color = colors.onSurface, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
								Text(if (episodeTitle == episodeChip) episodeChip else "$episodeChip  ·  $episodeTitle",
									color = colors.onSurfaceVariant, fontSize = 14.sp,
									fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis)
							}
							}
							"subtitles" -> PlainIcon(R.drawable.ic_ap_subtitles, "Subtitles") { dialog = PlayerDialog.SUBTITLES }
							"audio" -> PlainIcon(R.drawable.ic_ap_audio, "Audio") { dialog = PlayerDialog.AUDIO }
							"quality" -> if (AnimePlaybackSession.streams.size > 1) PlainIcon(R.drawable.ic_ap_aspect, "Video quality") { dialog = PlayerDialog.QUALITY }
							"more" -> PlainIcon(R.drawable.ic_ap_more, "More") { dialog = PlayerDialog.SETTINGS }
						}
					}

				}
				Spacer(Modifier.weight(1f))
				// time - seek bar - time on one row
				Row(verticalAlignment = Alignment.CenterVertically) {
					if(showTime) Text(formatTime(position), color = colors.onSurface, fontSize = 15.sp, modifier = Modifier.padding(start = 4.dp))
					SeekBar(Modifier.weight(1f).padding(horizontal = 8.dp))
					if(showTime) Text("−"+formatTime((duration-position).coerceAtLeast(0L)), color = colors.onSurface, fontSize = 15.sp, modifier = Modifier.padding(end = 4.dp))
				}
				Row(verticalAlignment = Alignment.CenterVertically) {
					val split = AnimePlayerPrefs.rightGroupStart(bottomBarActions)
					bottomBarActions.forEachIndexed { slot, action ->
						if (slot == split) Spacer(Modifier.weight(1f))
						when (action) {
							"lock" -> PlainIcon(R.drawable.ic_ap_unlock, "Lock") { locked = true }
							"rotate" -> PlainIcon(R.drawable.ic_ap_rotate, "Rotate") { toggleOrientation() }
							"speed" -> Row(
								Modifier.clip(RoundedCornerShape(if (angularPlayer) 0.dp else 12.dp)).clickable { dialog = PlayerDialog.SPEED }
									.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
							) {
								Icon(painterResource(R.drawable.ic_ap_speed), "Playback speed", tint = colors.primary, modifier = Modifier.size(20.dp))
								Text("%.2fx".format(speed), color = colors.onSurface, fontSize = 14.sp, modifier = Modifier.padding(start = 5.dp))
							}
							"pip" -> PlainIcon(R.drawable.ic_ap_pip, "Picture in picture") { enterPip() }
							"aspect" -> PlainIcon(R.drawable.ic_ap_aspect, "Aspect ratio") { cycleResize() }
							"exit" -> if (watchEnabled) PlainIcon(R.drawable.ic_ap_fullscreen_exit, "Exit fullscreen") { setFullscreen(false, viaRotation = false) }
						}
					}
				}
			}
			// Centre transport sits directly in the full-screen box: the column above is padded by the
			// camera cut-out / system bars, which would pull it off-centre.
			Row(
				Modifier.align(Alignment.Center),
				horizontalArrangement = Arrangement.spacedBy(72.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				PlainIcon(R.drawable.ic_ap_prev, "Previous episode", size = 64.dp, iconSize = 40.dp, enabled = previousIndex() in chapters.indices) { go(previousIndex()) }
				PlainIcon(
					if (isPlaying) R.drawable.ic_ap_pause else R.drawable.ic_ap_play,
					if (isPlaying) "Pause" else "Play",
					size = 80.dp, iconSize = 56.dp,
				) { togglePlay() }
				PlainIcon(
					R.drawable.ic_ap_next, "Next episode", size = 64.dp, iconSize = 40.dp, enabled = nextIndex() in chapters.indices,
				) { go(nextIndex()) }
			}
		}
	}

	@Composable
	private fun SeekBar(modifier: Modifier = Modifier) {
		val fraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
		ThinTrack(
			fraction = fraction,
			enabled = duration > 0,
			color = MaterialTheme.colorScheme.primary,
			trackHeight = 3.dp,
			thumb = 12.dp,
			modifier = modifier,
		) { f -> player?.let { if (duration > 0) it.seekTo((f * duration).toLong()) } }
	}

	@OptIn(ExperimentalLayoutApi::class)
	@Composable
	private fun ErrorCard(message: String, compact: Boolean, modifier: Modifier) {
		Surface(
			shape = RoundedCornerShape(if (angularPlayer) 0.dp else if (compact) 14.dp else 20.dp),
			color = MaterialTheme.colorScheme.errorContainer,
			modifier = modifier.padding(if (compact) 8.dp else 32.dp),
		) {
			Column(Modifier.padding(if (compact) 12.dp else 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
				Text(message, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = if (compact) 12.sp else 15.sp, maxLines = if (compact) 5 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
				Spacer(Modifier.height(if (compact) 6.dp else 12.dp))
				FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
					TextButton(onClick = {
						if (AnimePlaybackSession.streams.isEmpty()) {
							// the streams never resolved: ask the source again instead of replaying nothing
							startEpisode(resolveStreams = true)
						} else {
							AnimePlaybackSession.streams.getOrNull(streamIndex)?.probe = null
							attempts.clear()
							errorText = null; triedProxy = false; isBuffering = true; play()
						}
					}) { Text("Retry") }
					if (AnimePlaybackSession.streams.isNotEmpty()) {
						TextButton(onClick = {
							attempts.clear()
							errorText = null; triedProxy = true; isBuffering = true; play(useProxy = true)
						}) {
							Text("Use proxy")
						}
						TextButton(onClick = {
							val st = AnimePlaybackSession.streams.getOrNull(streamIndex)
							if (st == null || !AnimePlayerLauncher.launchExternal(this@AnimePlayerActivity, st, "$animeTitle — $episodeChip")) {
								Toast.makeText(this@AnimePlayerActivity, "No compatible video player available", Toast.LENGTH_SHORT).show()
							} else {
								finish()
							}
						}) { Text("Open externally") }
					}
					if (!compact) TextButton(onClick = { finish() }) { Text("Close") }
				}
			}
		}
	}

	@Composable
	private fun DialogHost() {
		val title = when (dialog) {
			PlayerDialog.STILL_WATCHING -> "Still watching?"
			PlayerDialog.SPEED -> "Playback speed"
			PlayerDialog.QUALITY -> "Server / quality"
			PlayerDialog.SUBTITLES -> "Subtitles"
			PlayerDialog.AUDIO -> "Audio track"
			PlayerDialog.EPISODES -> "Episodes"
			else -> "Settings"
		}
		PlayerPanel(
			title = title,
			subtitle = if (dialog == PlayerDialog.EPISODES) animeTitle.takeIf { it.isNotBlank() } else null,
			onBack = if (dialog == PlayerDialog.SETTINGS) null else ({ dialog = PlayerDialog.SETTINGS }),
			onClose = { dialog = PlayerDialog.NONE },
		) {
			when (dialog) {
				PlayerDialog.SETTINGS -> PanelScroll {
					if (chapters.size > 1) PanelMenuRow(R.drawable.ic_ap_episodes, "Episodes", "${chapters.size}") { dialog = PlayerDialog.EPISODES }
					PanelMenuRow(R.drawable.ic_ap_speed, "Playback speed", speedLabel(speed)) { dialog = PlayerDialog.SPEED }
					PanelMenuRow(R.drawable.ic_ap_subtitles, "Subtitles", null) { dialog = PlayerDialog.SUBTITLES }
					PanelMenuRow(R.drawable.ic_ap_audio, "Audio track", null) { dialog = PlayerDialog.AUDIO }
					if (index >= 0) PanelMenuRow(R.drawable.ic_ap_download, "Download episode", null) { dialog = PlayerDialog.NONE; downloadCurrentEpisode() }
					if (AnimePlaybackSession.streams.size > 1) {
						PanelMenuRow(R.drawable.ic_ap_settings, "Server / quality", qualityChip.takeIf { it.isNotBlank() }) { dialog = PlayerDialog.QUALITY }
					}
					PanelMenuRow(R.drawable.ic_ap_aspect, "Aspect ratio", RESIZE_LABELS[resizeIdx]) { cycleResize() }
					PanelMenuRow(R.drawable.ic_ap_pip, "Picture in picture", null) { dialog = PlayerDialog.NONE; enterPip() }
				}

				PlayerDialog.SPEED -> PanelScroll {
					SPEEDS.forEach { s ->
						PanelChoiceRow(speedLabel(s), s == speed) {
							speed = s
							player?.setPlaybackSpeed(s)
							dialog = PlayerDialog.NONE
						}
					}
				}

				PlayerDialog.QUALITY -> Column(Modifier.fillMaxSize()) {
					PanelChoiceRow("Remember for this anime", rememberPick) { rememberPick = !rememberPick }
					LazyColumn(Modifier.fillMaxSize()) {
						itemsIndexed(AnimePlaybackSession.streams) { i, st ->
							PanelChoiceRow(st.video.videoTitle.ifBlank { "Stream ${i + 1}" }, i == streamIndex && !chooseServer) { switchStream(i) }
						}
					}
				}

				PlayerDialog.SUBTITLES, PlayerDialog.AUDIO -> {
					val options = if (dialog == PlayerDialog.SUBTITLES) trackOptions(C.TRACK_TYPE_TEXT) else audioOptions()
					if (options.isEmpty() && dialog != PlayerDialog.AUDIO) {
						PanelEmpty("None available")
					} else {
						LazyColumn(Modifier.fillMaxSize()) {
							if (dialog == PlayerDialog.AUDIO) {
								items(listOf(0, 3, 6, 9)) { db ->
									PanelChoiceRow(if (db == 0) "Player boost off" else "Player boost +$db dB", gainDb == db) {
										gainDb = db
										AnimePlayerPrefs.setValue(this@AnimePlayerActivity, AnimePlayerPrefs.KEY_VOLUME_BOOST, db.toString())
										applyGain(player?.audioSessionId ?: 0)
									}
								}
							}
							items(options) { o ->
								PanelChoiceRow(o.label, o.selected) { o.onSelect(); dialog = PlayerDialog.NONE }
							}
						}
					}
				}

				PlayerDialog.EPISODES -> {
					val shown = AnimePlaybackSession.manga
					val listState = androidx.compose.foundation.lazy.rememberLazyListState(
						initialFirstVisibleItemIndex = (index - 1).coerceAtLeast(0),
					)
					LazyColumn(Modifier.fillMaxSize(), state = listState) {
						itemsIndexed(chapters) { i, chapter ->
							if (shown != null) {
								EpisodePanelRow(chapter, shown, coil, i == index) {
									dialog = PlayerDialog.NONE
									go(i)
								}
							}
						}
					}
				}

				PlayerDialog.STILL_WATCHING -> PanelScroll {
					PanelMenuRow(R.drawable.ic_ap_next, "Continue to next episode", null) {
						dialog = PlayerDialog.NONE
						if (pendingNextIndex in chapters.indices) go(pendingNextIndex)
					}
					PanelMenuRow(R.drawable.ic_ap_close, "Stop watching", null) { finish() }
				}

				PlayerDialog.NONE -> Unit
			}
		}
	}

	@Composable
	private fun RoundIcon(
		icon: Int,
		description: String,
		modifier: Modifier = Modifier,
		size: androidx.compose.ui.unit.Dp = 44.dp,
		enabled: Boolean = true,
		onClick: () -> Unit,
	) {
		val colors = MaterialTheme.colorScheme
		Box(
			modifier.size(size).clip(RoundedCornerShape(if (angularPlayer) 0.dp else size * 0.3f))
				.clickable(enabled = enabled, onClick = onClick),
			contentAlignment = Alignment.Center,
		) {
			Icon(
				painterResource(icon), description,
				tint = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = .38f),
				modifier = Modifier.size(size * 0.5f),
			)
		}
	}

	/** A bare white icon with a generous touch target, no background. */
	@Composable
	private fun PlainIcon(
		icon: Int,
		description: String,
		size: androidx.compose.ui.unit.Dp = 48.dp,
		iconSize: androidx.compose.ui.unit.Dp = 24.dp,
		enabled: Boolean = true,
		onClick: () -> Unit,
	) {
		val colors = MaterialTheme.colorScheme
		Box(
			Modifier.size(size).clip(RoundedCornerShape(if (angularPlayer) 0.dp else size * 0.3f)).clickable(enabled = enabled, onClick = onClick),
			contentAlignment = Alignment.Center,
		) {
			Icon(
				painterResource(icon), description,
				tint = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = .38f),
				modifier = Modifier.size(iconSize),
			)
		}
	}

	@Composable
	private fun Chip(text: String, modifier: Modifier = Modifier) {
		Text(
			text,
			modifier = modifier.clip(RoundedCornerShape(if (angularPlayer) 0.dp else 12.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 12.dp, vertical = 5.dp),
			color = MaterialTheme.colorScheme.onPrimaryContainer,
			fontSize = 13.sp,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
		)
	}

	@Composable
	private fun Pill(text: String) {
		val colors = MaterialTheme.colorScheme
		Text(
			text,
			color = colors.onSurface,
			fontSize = 16.sp,
			modifier = Modifier.clip(RoundedCornerShape(if (angularPlayer) 0.dp else 16.dp)).background(colors.surface.copy(alpha = .72f)).padding(horizontal = 18.dp, vertical = 12.dp),
		)
	}

	@Composable
	private fun GroupPill(content: @Composable () -> Unit) {
		val colors = MaterialTheme.colorScheme
		Row(
			Modifier.clip(RoundedCornerShape(if (angularPlayer) 0.dp else 16.dp)).background(colors.surface.copy(alpha = .72f)).padding(horizontal = 6.dp),
			verticalAlignment = Alignment.CenterVertically,
		) { content() }
	}

	@Composable
	private fun PillIcon(icon: Int, description: String, onClick: () -> Unit) {
		val colors = MaterialTheme.colorScheme
		Box(Modifier.size(46.dp).clip(RoundedCornerShape(if (angularPlayer) 0.dp else 12.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
			Icon(painterResource(icon), description, tint = colors.onSurface, modifier = Modifier.size(22.dp))
		}
	}

	// --- actions --------------------------------------------------------------------------------

	private fun togglePlay() {
		val p = player ?: return
		if (p.isPlaying) p.pause() else p.play()
	}

	private fun seekBy(deltaMs: Long) {
		val p = player ?: return
		p.seekTo((p.currentPosition + deltaMs).coerceIn(0L, if (p.duration > 0) p.duration else Long.MAX_VALUE))
	}

	/** Switches to another server / quality of the same episode; the position is saved first and restored on start. */
	/**
	 * @param fromAudio the stream was chosen as an audio option (the Sub / Dub twin of the playing one), so
	 * the "Remember for this anime" server is left alone.
	 */
	private fun switchStream(i: Int, fromAudio: Boolean = false) {
		dialog = PlayerDialog.NONE
		val choosing = chooseServer
		if (i == streamIndex && !choosing) return
		saveProgress()
		chooseServer = false
		// The user took control: no more quiet server fallbacks, and the preset no longer swaps this stream.
		autoPicked = false
		userPickedStream = true
		// Picking a Dub stream means Dub, for now; the saved preset stays as it is
		AnimeStreamAutoPicker.explicitPresetOf(AnimePlaybackSession.streams.getOrNull(i))?.let { setTempPreset(it) }
		streamIndex = i
		AnimePlaybackSession.streamIndex = i
		val title = AnimePlaybackSession.streams.getOrNull(i)?.video?.videoTitle
		lastServerTitle = title
		if (!fromAudio) {
			if (rememberPick) {
				AnimePlaybackSession.setRememberedServer(this, manga, title)
			} else if (choosing) {
				AnimePlaybackSession.setRememberedServer(this, manga, null)
			}
		}
		attempts.clear()
		triedProxy = false
		errorText = null
		updateLabels()
		isBuffering = true
		play()
	}

	// --- watch page actions ---------------------------------------------------------------------

	private fun downloadCurrentEpisode() {
		chapters.getOrNull(index)?.let { downloadEpisodes(listOf(it)) }
	}

	/** Queues these episodes with the app's download manager: the same queue and screen as manga downloads. */
	private fun downloadEpisodes(episodes: List<MangaChapter>) {
		val m = pageManga ?: return
		if (episodes.isEmpty()) return
		val task = org.koitharu.kotatsu.download.ui.worker.DownloadTask(
			mangaId = m.id,
			isPaused = false,
			isSilent = false,
			chaptersIds = episodes.map { it.id }.toLongArray(),
			destination = null,
			format = null,
			allowMeteredNetwork = true,
		)
		lifecycleScope.launch {
			val started = runCatching { downloadScheduler.schedule(listOf(m to task)) }.isSuccess
			val label = if (episodes.size == 1) AnimePlaybackSession.episodeLabel(episodes.first()) else "${episodes.size} episodes"
			Toast.makeText(
				this@AnimePlayerActivity,
				if (started) "Downloading $label" else "Could not start the download",
				Toast.LENGTH_SHORT,
			).show()
		}
	}

	private fun addNote(text: String) {
		val m = pageManga ?: return
		val now = System.currentTimeMillis()
		val onEpisode = index >= 0 && player != null
		val note = AnimeNote(
			id = now,
			positionMs = if (onEpisode) position else -1L,
			episode = if (index >= 0) episodeChip else "Anime note",
			createdAt = now,
			text = text,
		)
		notes = listOf(note) + notes
		AnimeNotes.save(this, m.id, notes)
	}

	private fun deleteNote(note: AnimeNote) {
		val m = pageManga ?: return
		notes = notes.filter { it.id != note.id }
		AnimeNotes.save(this, m.id, notes)
	}

	/** Tapping a timestamped note jumps there, when its episode is the one playing. */
	private fun jumpToNote(note: AnimeNote) {
		val p = player ?: return
		if (note.positionMs >= 0 && note.episode == episodeChip) p.seekTo(note.positionMs)
	}

	private fun changeAudioPreset(preset: String) {
		// An explicit choice of the preset itself replaces any temporary one and lets streams follow it again
		tempPreset = null
		userPickedStream = false
		audioPreset = preset
		AnimePlaybackSession.setAudioPreset(this, preset)
		// Apply to what is playing right now as well, not only to the next episode.
		if (player != null) {
			presetApplied = false
			player?.let { exo ->
				exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
					.setPreferredAudioLanguages(*if (preset == "dub") arrayOf("en", "eng") else arrayOf("ja", "jpn"))
					.build()
			}
			if (!applyAudioPreset(tracks)) switchStreamForPreset(preset)
		}
	}

	// --- fullscreen / orientation ---------------------------------------------------------------

	/** Back leaves fullscreen first when there is a watch page to return to, else closes the player. */
	private fun handleBack() {
		if (fullscreen && watchEnabled) setFullscreen(false, viaRotation = false)
		else if (isPlaying && AnimePlayerPrefs.enabled(this,"confirm_leave",false)) leaving=true
		else finish()
	}

	/**
	 * Moves between the watch page and fullscreen without touching the player. The fullscreen button locks
	 * landscape; turning the phone sideways enters fullscreen too and turning it back leaves it again.
	 */
	private fun setFullscreen(on: Boolean, viaRotation: Boolean) {
		if (!watchEnabled) return
		fullscreen = on
		controlsVisible = true
		handler.removeCallbacksAndMessages(null)
		if (on) {
			requestedOrientation = if (viaRotation) {
				ActivityInfo.SCREEN_ORIENTATION_USER
			} else {
				ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
			}
			hideSystemBars()
		} else {
			showSystemBars()
			if (viaRotation) {
				requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER
			} else {
				// Force portrait once, then hand rotation back to the user so the phone is not stuck upright.
				requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
				handler.postDelayed({ if (!fullscreen) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER }, 1500)
			}
		}
	}

	override fun onConfigurationChanged(newConfig: Configuration) {
		super.onConfigurationChanged(newConfig)
		if (!watchEnabled || inPip) return
		// A manual Rotate keeps fullscreen. Only automatic rotation returns to the watch page.
		if (fullscreen && requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) return
		val landscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
		if (landscape && !fullscreen) setFullscreen(true, viaRotation = true)
		else if (!landscape && fullscreen) setFullscreen(false, viaRotation = true)
	}

	private fun toggleOrientation() {
		requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
			ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
		} else {
			ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
		}
	}

	private fun cycleResize() {
		resizeIdx = (resizeIdx + 1) % RESIZE_MODES.size
		playerView.resizeMode = RESIZE_MODES[resizeIdx]
	}

	private fun enterPip() {
		runCatching {
			enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
		}
	}

	private fun speedLabel(s: Float) = if (s == 1f) "Normal" else "${s}x".replace(".0x", "x")

	private fun formatTime(ms: Long): String {
		val total = (ms / 1000).coerceAtLeast(0)
		val h = total / 3600
		val m = (total % 3600) / 60
		val s = total % 60
		return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
	}

	private fun showSystemBars() {
		WindowInsetsControllerCompat(window, window.decorView).apply {
			show(WindowInsetsCompat.Type.systemBars())
			isAppearanceLightStatusBars = false
		}
	}

	private fun hideSystemBars() {
		WindowInsetsControllerCompat(window, window.decorView).apply {
			systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
			hide(WindowInsetsCompat.Type.systemBars())
		}
	}

	override fun onWindowFocusChanged(hasFocus: Boolean) {
		super.onWindowFocusChanged(hasFocus)
		if (hasFocus && fullscreen) hideSystemBars()
	}

	override fun onUserLeaveHint() {
		super.onUserLeaveHint()
		if (player?.isPlaying == true && !locked && AnimePlayerPrefs.enabled(this, AnimePlayerPrefs.KEY_AUTO_PIP, true)) enterPip()
	}

	override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
		super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
		inPip = isInPictureInPictureMode
	}

	override fun onStop() {
		endHold()
		super.onStop()
		saveProgress()
		if (!isInPictureInPictureMode) player?.pause()
	}

	override fun onDestroy() {
		handler.removeCallbacksAndMessages(null)
		releasePlayer()
		super.onDestroy()
	}

	companion object {
		/** Chapter to open; -1 resumes from history. */
		const val EXTRA_CHAPTER_ID = "chapter_id"

		/** Open the watch page with no episode picked, waiting for the user to choose. */
		const val EXTRA_WAITING = "waiting"

		/** Skip the watch page and start in fullscreen landscape (Settings > Player > Direct landscape). */
		const val EXTRA_FULLSCREEN = "fullscreen"

		private const val PREFS = "deepsync_anime_player"
		val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
		val RESIZE_MODES = listOf(
			AspectRatioFrameLayout.RESIZE_MODE_FIT,
			AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
			AspectRatioFrameLayout.RESIZE_MODE_FILL,
		)
		val RESIZE_LABELS = listOf("Fit", "Zoom", "Stretch")
	}
}
