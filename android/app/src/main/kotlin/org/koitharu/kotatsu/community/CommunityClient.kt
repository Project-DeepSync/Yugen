package org.koitharu.kotatsu.community

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.sync.backend.SecretStore

enum class CommunityMediaType(val apiValue: String) {
	ANIME("ANIME"),
	MANGA("MANGA"),
	NOVEL("NOVEL"),
	MOVIES("MOVIES"),
}

data class CommunitySession(
	val server: String,
	val name: String,
	val token: String,
	val provider: String = "email",
	val avatarUrl: String = "",
)

data class CommunityTarget(
	val mediaType: CommunityMediaType,
	val source: String,
	val workKey: String,
	val workTitle: String,
	val coverUrl: String = "",
	val publicUrl: String = "",
	val chapterKey: String,
	val chapterTitle: String,
	val chapterNumber: Float? = null,
	val isMovie: Boolean = false,
)

class CommunityError(message: String, val status: Int = 0) : Exception(message)

object CommunityPrefs {
	private const val PREFS_NAME = "novel_discussion"
	private const val KEY_SERVER = "server"
	private const val ACCOUNT_KEY = "novel_realm_account"
	val DEFAULT_SERVER = if (org.koitharu.kotatsu.BuildConfig.LOCAL_COMMUNITY) {
		"http://127.0.0.1:8787"
	} else "https://yugen-community.onrender.com"

	fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

	fun serverUrl(@Suppress("UNUSED_PARAMETER") context: Context): String = DEFAULT_SERVER

	fun existingGithubToken(context: Context): String? =
		SecretStore(context.applicationContext).get("github_token")?.takeIf { it.isNotBlank() }

	fun activeMediaType(settings: org.koitharu.kotatsu.core.prefs.AppSettings): CommunityMediaType =
		when (settings.homeMode) {
			org.koitharu.kotatsu.home.ui.model.HomeMode.MANGA -> CommunityMediaType.MANGA
			org.koitharu.kotatsu.home.ui.model.HomeMode.NOVEL -> CommunityMediaType.NOVEL
			org.koitharu.kotatsu.home.ui.model.HomeMode.ANIME -> {
				if (settings.streamingKind == org.koitharu.kotatsu.home.ui.model.StreamingKind.TV_MOVIES) {
					CommunityMediaType.MOVIES
				} else {
					CommunityMediaType.ANIME
				}
			}
		}

	suspend fun loadSession(context: Context): CommunitySession? = withContext(Dispatchers.IO) {
		val server = serverUrl(context)
		val store = SecretStore(context.applicationContext)
		val raw = (if (isLocalPreview(context)) store.get("community_preview") else null)
			?: store.get(ACCOUNT_KEY) ?: return@withContext null
		val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@withContext null
		if (obj.optString("server") != server) return@withContext null
		val token = obj.optString("token")
		if (token.isBlank()) return@withContext null
		CommunitySession(
			server = server,
			name = obj.optString("name").ifBlank { "Reader" },
			token = token,
			provider = obj.optString("provider").ifBlank { "email" },
			avatarUrl = obj.optString("avatarUrl"),
		)
	}

	suspend fun saveSession(context: Context, session: CommunitySession) = withContext(Dispatchers.IO) {
		val data = JSONObject()
			.put("server", session.server.trimEnd('/'))
			.put("name", session.name)
			.put("token", session.token)
			.put("provider", session.provider)
			.put("avatarUrl", session.avatarUrl)
		val key = if (isLocalPreview(context)) "community_preview" else ACCOUNT_KEY
		SecretStore(context.applicationContext).set(key, data.toString())
		revision.value += 1
	}

	suspend fun clearSession(context: Context) = withContext(Dispatchers.IO) {
		if (CommunityAlertWorker.enabled(context)) CommunityAlertWorker.enable(context, false)
		val store = SecretStore(context.applicationContext)
		if (isLocalPreview(context)) store.set("community_preview", "{}") else store.set(ACCOUNT_KEY, null)
		revision.value += 1
	}

	private val revision = kotlinx.coroutines.flow.MutableStateFlow(0L)
	internal val sessionChanges: kotlinx.coroutines.flow.StateFlow<Long> = revision

	internal suspend fun verify(session: CommunitySession): Long = withContext(Dispatchers.IO) {
		val api = CommunityClient(session.server, session.token)
		JSONObject(api.request("users/me")).getLong("id").also { require(it > 0) }
	}

	internal fun isLocalPreview(context: Context) = org.koitharu.kotatsu.BuildConfig.DEBUG &&
		serverUrl(context) == "http://127.0.0.1:8787"

	internal suspend fun localTester(context: Context): CommunitySession = withContext(Dispatchers.IO) {
		check(isLocalPreview(context))
		val api = CommunityClient(serverUrl(context))
		check(JSONObject(api.request("health")).optString("storage") == "sqlite")
		val existing = loadSession(context)
		if (existing != null) {
			try {
				verify(existing)
				return@withContext existing
			} catch (e: CommunityError) {
				if (e.status != 401) throw e
			}
		}
		val id = java.util.UUID.randomUUID()
		val tester = api.registerEmail("tester-$id@example.invalid", java.util.UUID.randomUUID().toString(), "Yugen Tester")
		verify(tester)
		saveSession(context, tester.copy(provider = "local test"))
		tester.copy(provider = "local test")
	}

	fun launchOAuthSignIn(context: Context, provider: String) {
		val server = serverUrl(context)
		val startUrl = Uri.parse("$server/api/auth/$provider/start")
			.buildUpon()
			.appendQueryParameter("app_redirect", "yugen://auth/callback")
			.build()
		val intent = Intent(Intent.ACTION_VIEW, startUrl).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		context.startActivity(intent)
	}
}

class CommunityClient(
	private val server: String,
	private val token: String = "",
) {
	companion object {
		private val sharedClient: OkHttpClient by lazy {
			OkHttpClient.Builder().followRedirects(false).retryOnConnectionFailure(false)
				.readTimeout(75, java.util.concurrent.TimeUnit.SECONDS)
				.build()
		}
	}

	private val client: OkHttpClient get() = sharedClient

	fun request(
		path: String,
		method: String = "GET",
		body: JSONObject? = null,
		postKey: String? = null,
	): String {
		val cleanServer = server.trimEnd('/')
		val req = Request.Builder().url("$cleanServer/api/$path")
		// Wireless ADB can drop an idle forwarded socket. Never replay a write.
		if (cleanServer.startsWith("http://127.0.0.1:")) req.header("Connection", "close")
		if (postKey != null) req.header("Idempotency-Key", postKey)
		if (token.isNotBlank()) req.header("Authorization", "Bearer $token")
		val reqBody = body?.toString()?.toRequestBody("application/json; charset=utf-8".toMediaType())
		when (method.uppercase()) {
			"GET" -> req.get()
			"POST" -> req.post(reqBody ?: "{}".toRequestBody("application/json".toMediaType()))
			"PUT" -> req.put(reqBody ?: "{}".toRequestBody("application/json".toMediaType()))
			"PATCH" -> req.patch(reqBody ?: "{}".toRequestBody("application/json".toMediaType()))
			"DELETE" -> if (reqBody != null) req.delete(reqBody) else req.delete()
			else -> req.method(method, reqBody)
		}
		client.newCall(req.build()).execute().use { response ->
			val raw = response.body.string()
			if (!response.isSuccessful) {
				val serverError = runCatching { JSONObject(raw).optString("error") }.getOrNull().orEmpty()
				throw CommunityError(
					serverError.ifBlank {
						when (response.code) {
							401 -> "Sign in in Settings → Community profile to continue."
							403 -> "Access denied for this action."
							429 -> "Too many requests. Try again shortly."
							else -> "Community server returned HTTP ${response.code}."
						}
					},
					response.code,
				)
			}
			return raw
		}
	}

	fun loginEmail(email: String, password: String): CommunitySession {
		val res = JSONObject(request("auth/login", "POST", JSONObject().put("email", email.trim()).put("password", password)))
		val avatar = res.optJSONObject("user")?.optString("avatarUrl").orEmpty()
		return CommunitySession(server, res.optString("pseudo", "Reader"), res.getString("token"), "email", avatar)
	}

	fun registerEmail(email: String, password: String, pseudo: String): CommunitySession {
		val payload = JSONObject()
			.put("email", email.trim())
			.put("password", password)
			.put("pseudo", pseudo.trim())
		val res = JSONObject(request("auth/register", "POST", payload))
		val avatar = res.optJSONObject("user")?.optString("avatarUrl").orEmpty()
		return CommunitySession(server, res.optString("pseudo", "Reader"), res.getString("token"), "email", avatar)
	}

	fun loginGoogleToken(idToken: String): CommunitySession {
		val res = JSONObject(request("auth/google", "POST", JSONObject().put("idToken", idToken)))
		val avatar = res.optJSONObject("user")?.optString("avatarUrl").orEmpty()
		return CommunitySession(server, res.optString("pseudo", "Reader"), res.getString("token"), "google", avatar)
	}

	fun loginGitHubToken(accessToken: String): CommunitySession {
		val res = JSONObject(request("auth/github", "POST", JSONObject().put("accessToken", accessToken)))
		val avatar = res.optJSONObject("user")?.optString("avatarUrl").orEmpty()
		return CommunitySession(server, res.optString("pseudo", "Reader"), res.getString("token"), "github", avatar)
	}

	fun updateProfile(pseudo: String? = null, avatarUrl: String? = null): JSONObject {
		val payload = JSONObject()
		if (pseudo != null) payload.put("pseudo", pseudo)
		if (avatarUrl != null) payload.put("avatarUrl", avatarUrl)
		return JSONObject(request("users/me", "PATCH", payload))
	}

	fun resolveThread(target: CommunityTarget, includeComments: Boolean = false, size: Int = 20): JSONObject {
		val payload = JSONObject()
			.put("mediaType", target.mediaType.apiValue)
			.put("source", target.source)
			.put("workKey", target.workKey)
			.put("workTitle", target.workTitle)
			.put("coverUrl", target.coverUrl)
			.put("publicUrl", target.publicUrl)
			.put("chapterKey", target.chapterKey)
			.put("chapterTitle", target.chapterTitle)
			.put("includeComments", includeComments)
			.put("size", size)
		target.chapterNumber?.let { payload.put("chapterNumber", it) }
		return JSONObject(request("threads/resolve", "POST", payload))
	}

	fun getComments(threadId: Long, page: Int = 0, size: Int = 20): JSONObject =
		JSONObject(request("threads/$threadId/comments?page=$page&size=$size", "GET"))

	fun getPassageComments(threadId: Long, blockIndex: Int): JSONObject =
		JSONObject(request("threads/$threadId/passages/$blockIndex/comments", "GET"))

	fun postPassageComment(threadId: Long, blockIndex: Int, body: String, spoiler: Boolean = false): JSONObject =
		JSONObject(
			request(
				"threads/$threadId/passages/comments",
				"POST",
				JSONObject().put("blockIndex", blockIndex).put("body", body.trim()).put("spoiler", spoiler),
			),
		)

	fun reactPassage(threadId: Long, blockIndex: Int, emoji: String): JSONObject =
		JSONObject(
			request(
				"threads/$threadId/passages/reactions",
				"PUT",
				JSONObject().put("blockIndex", blockIndex).put("emoji", emoji),
			),
		)

	fun postComment(
		threadId: Long,
		body: String,
		parentId: Long? = null,
		blockIndex: Int? = null,
		poll: List<String> = emptyList(),
		spoiler: Boolean = false,
		timestampSec: Int? = null,
		pageNumber: Int? = null,
		imageUrl: String? = null,
		postKey: String? = null,
	): JSONObject {
		val payload = JSONObject().put("body", body.trim()).put("spoiler", spoiler)
		if (poll.isNotEmpty()) payload.put("poll", JSONArray(poll))
		if (blockIndex != null) payload.put("blockIndex", blockIndex)
		if (parentId != null) payload.put("parentId", parentId)
		if (timestampSec != null) payload.put("timestampSec", timestampSec)
		if (pageNumber != null) payload.put("pageNumber", pageNumber)
		if (!imageUrl.isNullOrBlank()) payload.put("imageUrl", imageUrl)
		return JSONObject(request("threads/$threadId/comments", "POST", payload, postKey))
	}

	internal fun messageImage(path: String): ByteArray {
		require(path.matches(Regex("/api/message-media/dm_[a-zA-Z0-9_-]+")))
		val request = Request.Builder().url(server.trimEnd('/') + path)
			.header("Authorization", "Bearer $token").build()
		return client.newCall(request).execute().use { response ->
			check(response.isSuccessful)
			response.body.bytes()
		}
	}

	internal fun uploadImage(image: UploadImage, direct: Boolean = false): String {
		val (bytes, mimeType) = image
		val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
		val res = JSONObject(request(if (direct) "message-media/upload" else "media/upload", "POST", JSONObject().put("dataBase64", b64).put("mimeType", mimeType)))
		return res.getString("url")
	}

	fun voteComment(commentId: Long, value: Int): JSONObject =
		JSONObject(request("comments/$commentId/vote", "PUT", JSONObject().put("value", value)))

	fun reactComment(commentId: Long, emoji: String): JSONObject =
		JSONObject(request("comments/$commentId/reactions", "PUT", JSONObject().put("emoji", emoji)))

	fun deleteComment(commentId: Long) {
		request("comments/$commentId", "DELETE")
	}

	fun getSocialFeed(cursor: String = "", limit: Int = 20, mediaType: CommunityMediaType? = null): JSONObject {
		val base = "social/feed?limit=$limit" + if (cursor.isBlank()) "" else "&cursor=${Uri.encode(cursor)}"
		val path = if (mediaType != null) "$base&mediaType=${mediaType.apiValue}" else base
		return JSONObject(request(path, "GET"))
	}

	fun postSocial(
		text: String,
		spoiler: Boolean = false,
		imageUrl: String? = null,
		postKey: String? = null,
		mediaType: CommunityMediaType = CommunityMediaType.NOVEL,
	): JSONObject {
		val payload = JSONObject()
			.put("text", text.trim())
			.put("spoiler", spoiler)
			.put("mediaType", mediaType.apiValue)
		if (!imageUrl.isNullOrBlank()) payload.put("imageUrl", imageUrl)
		return JSONObject(request("social/posts", "POST", payload, postKey))
	}

	fun reactSocialPost(postId: Long, emoji: String): JSONObject =
		JSONObject(request("social/posts/$postId/reaction", "PUT", JSONObject().put("emoji", emoji)))

	fun voteSocialPost(postId: Long, value: Int): JSONObject =
		JSONObject(request("social/posts/$postId/vote", "PUT", JSONObject().put("value", value)))

	fun getSocialPostReplies(postId: Long): List<JSONObject> {
		val arr = JSONObject(request("social/posts/$postId/replies", "GET")).optJSONArray("items") ?: JSONArray()
		return (0 until arr.length()).map { arr.getJSONObject(it) }
	}

	fun replySocialPost(postId: Long, body: String): JSONObject =
		JSONObject(request("social/posts/$postId/replies", "POST", JSONObject().put("body", body.trim())))

	fun getMyQuotes(): List<JSONObject> {
		val arr = JSONObject(request("me/quotes", "GET")).optJSONArray("items") ?: JSONArray()
		return (0 until arr.length()).map { arr.getJSONObject(it) }
	}

	fun createQuoteCard(
		quotedText: String,
		workTitle: String,
		authorName: String,
		chapterTitle: String,
		coverUrl: String,
		mediaType: CommunityMediaType,
		source: String,
		workKey: String,
		template: String,
		backdrop: String,
		blurRadius: Float,
		fontFamily: String,
		textAlign: String,
		italic: Boolean,
		signature: String,
		spoiler: Boolean,
		shareToFeed: Boolean,
		caption: String,
	): JSONObject {
		val payload = JSONObject()
			.put("quotedText", quotedText)
			.put("workTitle", workTitle)
			.put("authorName", authorName)
			.put("chapterTitle", chapterTitle)
			.put("coverUrl", coverUrl)
			.put("mediaType", mediaType.apiValue)
			.put("source", source)
			.put("workKey", workKey)
			.put("template", template)
			.put("backdrop", backdrop)
			.put("blurRadius", blurRadius.toDouble())
			.put("fontFamily", fontFamily)
			.put("textAlign", textAlign)
			.put("italic", italic)
			.put("signature", signature)
			.put("spoiler", spoiler)
			.put("shareToFeed", shareToFeed)
			.put("caption", caption)
		return JSONObject(request("quotes", "POST", payload))
	}

	fun deleteQuoteCard(quoteId: Long) {
		request("quotes/$quoteId", "DELETE")
	}

	fun getReviews(workId: Long): JSONObject =
		JSONObject(request("works/$workId/reviews", "GET"))

	fun getReviewSummary(workId: Long): JSONObject =
		JSONObject(request("works/$workId/reviews/summary", "GET"))

	fun submitReview(workId: Long, rating: Int, title: String, body: String, spoiler: Boolean = false): JSONObject =
		JSONObject(
			request(
				"works/$workId/reviews",
				"PUT",
				JSONObject().put("rating", rating).put("title", title).put("body", body).put("spoiler", spoiler),
			),
		)
}
