package org.koitharu.kotatsu.anime.player

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import eu.kanade.tachiyomi.network.NetworkHelper
import org.koitharu.kotatsu.anime.AnimeStream
import org.koitharu.kotatsu.anime.ui.AnimeStreamPickerActivity
import org.koitharu.kotatsu.core.model.parcelable.ParcelableManga
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

object AnimePlayerLauncher {
	private const val PREFS = "deepsync_anime"
	private const val KEY_PLAYER = "external_player"
	const val INTERNAL = "internal"
	const val ASK = "ask"

	fun selectedPlayer(context: Context): String {
		val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
		return prefs.getString(KEY_PLAYER, null)
			?: if (prefs.getBoolean("use_vlc", false)) "org.videolan.vlc" else INTERNAL
	}

	fun setPlayer(context: Context, player: String) {
		context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_PLAYER, player).apply()
	}

	fun installedPlayers(context: Context): Map<String, String> {
		val pm = context.packageManager
		val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("http://127.0.0.1/video.mp4"), "video/*")
		return pm.queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
			.filter { it.activityInfo.exported && it.activityInfo.packageName != context.packageName }
			.sortedBy { it.loadLabel(pm).toString().lowercase() }
			.associate { it.activityInfo.packageName to it.loadLabel(pm).toString() }
	}

	fun openEpisode(context: Context, manga: Manga, chapterId: Long = -1L, incognito: Boolean = false) {
		// Carried for the whole session: the player and every next episode honour it
		AnimePlaybackSession.incognito = incognito
		if (selectedPlayer(context) != INTERNAL) {
			val intent = Intent(context, AnimeStreamPickerActivity::class.java)
				.putExtra(AppRouter.KEY_MANGA, ParcelableManga(manga, withDescription = false))
				.putExtra(AnimeStreamPickerActivity.EXTRA_CHAPTER_ID, chapterId)
			if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
			context.startActivity(intent)
			return
		}
		startPlayer(context, manga, chapterId, waiting = false, fullscreen = AnimePlayerPrefs.isDirectLandscape(context))
	}

	/**
	 * The "N episodes" pill: opens the watch page with no episode picked, waiting for the user to choose one.
	 * Returns false when the watch page is not in use (Direct landscape, or an external player) so the caller can
	 * fall back to its own episode list.
	 */
	fun openEpisodeList(context: Context, manga: Manga, incognito: Boolean = false): Boolean {
		if (selectedPlayer(context) != INTERNAL || AnimePlayerPrefs.isDirectLandscape(context)) return false
		AnimePlaybackSession.incognito = incognito
		startPlayer(context, manga, -1L, waiting = true, fullscreen = false)
		return true
	}

	private fun startPlayer(context: Context, manga: Manga, chapterId: Long, waiting: Boolean, fullscreen: Boolean) {
		val intent = Intent(context, AnimePlayerActivity::class.java)
			.putExtra(AppRouter.KEY_MANGA, ParcelableManga(manga, withDescription = true))
			.putExtra(AnimePlayerActivity.EXTRA_CHAPTER_ID, chapterId)
			.putExtra(AnimePlayerActivity.EXTRA_WAITING, waiting)
			.putExtra(AnimePlayerActivity.EXTRA_FULLSCREEN, fullscreen)
		if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		context.startActivity(intent)
	}

	/** Starts playback of the chosen stream: externally if that is the default, else built-in. */
	fun play(
		context: Context,
		manga: Manga,
		chapters: List<MangaChapter>,
		index: Int,
		streams: List<AnimeStream>,
		streamIndex: Int,
	) {
		AnimePlaybackSession.begin(manga, chapters, index, streams, streamIndex)
		val stream = streams[streamIndex]
		if (selectedPlayer(context) != INTERNAL) {
			val separateAudio = stream.video.audioTracks.isNotEmpty() || stream.probe?.separateAudio == true
			if (!separateAudio && launchExternal(context, stream, "${manga.title} — ${AnimePlaybackSession.episodeLabel(chapters[index])}")) return
			Toast.makeText(context, if (separateAudio) "Using built-in playback for separate audio tracks"
				else "External player unavailable. Using built-in playback", Toast.LENGTH_SHORT).show()
		}
		val intent = Intent(context, AnimePlayerActivity::class.java)
		if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		context.startActivity(intent)
	}

	fun launchExternal(context: Context, stream: AnimeStream, title: String): Boolean {
		val target = selectedPlayer(context)
		val ask = target == ASK || target == INTERNAL
		if (ask && installedPlayers(context).isEmpty()) return false
		val video = stream.video
		val client = stream.client ?: Injekt.get<NetworkHelper>().client
		val headers = buildMap {
			video.headers?.let { h -> for (i in 0 until h.size) put(h.name(i), h.value(i)) }
		}
		val url = AnimeStreamProxy.proxyUrl(client, video.videoUrl, headers)
		val intent = Intent(Intent.ACTION_VIEW).apply {
			if (!ask) setPackage(target)
			setDataAndTypeAndNormalize(Uri.parse(url), "video/*")
			putExtra("title", title)
			video.subtitleTracks.firstOrNull()?.let {
				putExtra("subtitles_location", AnimeStreamProxy.proxyUrl(client, it.url, headers))
			}
			if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		}
		return try {
			val launch = if (ask) Intent.createChooser(intent, "Choose video player") else intent
			if (context !is Activity) launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
			context.startActivity(launch)
			true
		} catch (_: SecurityException) {
			false
		} catch (_: ActivityNotFoundException) {
			false
		}
	}
}
