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
}

data class CommunitySession(
	val server: String,
	val name: String,
	val token: String,
	val provider: String = "email",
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
)

class CommunityError(message: String) : Exception(message)

object CommunityPrefs {
	private const val PREFS_NAME = "novel_discussion"
	private const val KEY_SERVER = "server"
	private const val ACCOUNT_KEY = "novel_realm_account"
	const val DEFAULT_SERVER = "https://yugen-community.onrender.com"

	fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

	fun serverUrl(context: Context): String {
		val raw = prefs(context).getString(KEY_SERVER, DEFAULT_SERVER).orEmpty().trim().trimEnd('/')
		return raw.ifBlank { DEFAULT_SERVER }
	}

	fun setServerUrl(context: Context, url: String) {
		val clean = url.trim().trimEnd('/')
		prefs(context).edit().putString(KEY_SERVER, clean.ifBlank { DEFAULT_SERVER }).apply()
	}

	fun isValidServerUrl(url: String): Boolean {
		val parsed = url.trim().trimEnd('/').toHttpUrlOrNull() ?: return false
		val schemeOk = parsed.isHttps || parsed.host in setOf("localhost", "127.0.0.1", "10.0.2.2") || parsed.host.startsWith("192.168.")
		return schemeOk && parsed.username.isEmpty() && parsed.password.isEmpty() && parsed.query == null && parsed.fragment == null
	}

	suspend fun loadSession(context: Context): CommunitySession? = withContext(Dispatchers.IO) {
		val server = serverUrl(context)
		val raw = SecretStore(context.applicationContext).get(ACCOUNT_KEY) ?: return@withContext null
		val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@withContext null
		if (obj.optString("server") != server) return@withContext null
		val token = obj.optString("token")
		if (token.isBlank()) return@withContext null
		CommunitySession(
			server = server,
			name = obj.optString("name").ifBlank { "Reader" },
			token = token,
			provider = obj.optString("provider").ifBlank { "email" },
		)
	}

	suspend fun saveSession(context: Context, session: CommunitySession) = withContext(Dispatchers.IO) {
		val data = JSONObject()
			.put("server", session.server.trimEnd('/'))
			.put("name", session.name)
			.put("token", session.token)
			.put("provider", session.provider)
		SecretStore(context.applicationContext).set(ACCOUNT_KEY, data.toString())
		setServerUrl(context, session.server)
	}

	suspend fun clearSession(context: Context) = withContext(Dispatchers.IO) {
		SecretStore(context.applicationContext).set(ACCOUNT_KEY, null)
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
	private val client: OkHttpClient by lazy {
		OkHttpClient.Builder().followRedirects(false).retryOnConnectionFailure(false).build()
	}

	fun request(
		path: String,
		method: String = if (body != null) "POST" else "GET",
		body: JSONObject? = null,
		postKey: String? = null,
	): String {
		val cleanServer = server.trimEnd('/')
		val req = Request.Builder().url("$cleanServer/api/$path")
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
				)
			}
			return raw
		}
	}

	fun loginEmail(email: String, password: String): CommunitySession {
		val res = JSONObject(request("auth/login", "POST", JSONObject().put("email", email.trim()).put("password", password)))
		return CommunitySession(server, res.optString("pseudo", "Reader"), res.getString("token"), "email")
	}

	fun registerEmail(email: String, password: String, pseudo: String): CommunitySession {
		val payload = JSONObject()
			.put("email", email.trim())
			.put("password", password)
			.put("pseudo", pseudo.trim())
		val res = JSONObject(request("auth/register", "POST", payload))
		return CommunitySession(server, res.optString("pseudo", "Reader"), res.getString("token"), "email")
	}

	fun loginGoogleToken(idToken: String): CommunitySession {
		val res = JSONObject(request("auth/google", "POST", JSONObject().put("idToken", idToken)))
		return CommunitySession(server, res.optString("pseudo", "Reader"), res.getString("token"), "google")
	}

	fun loginGitHubToken(accessToken: String): CommunitySession {
		val res = JSONObject(request("auth/github", "POST", JSONObject().put("accessToken", accessToken)))
		return CommunitySession(server, res.optString("pseudo", "Reader"), res.getString("token"), "github")
	}

	fun resolveThread(target: CommunityTarget): JSONObject {
		val payload = JSONObject()
			.put("mediaType", target.mediaType.apiValue)
			.put("source", target.source)
			.put("workKey", target.workKey)
			.put("workTitle", target.workTitle)
			.put("coverUrl", target.coverUrl)
			.put("publicUrl", target.publicUrl)
			.put("chapterKey", target.chapterKey)
			.put("chapterTitle", target.chapterTitle)
		target.chapterNumber?.let { payload.put("chapterNumber", it) }
		return JSONObject(request("threads/resolve", "POST", payload))
	}

	fun getComments(threadId: Long, page: Int = 0, size: Int = 20): JSONObject =
		JSONObject(request("threads/$threadId/comments?page=$page&size=$size", "GET"))

	fun postComment(
		threadId: Long,
		body: String,
		parentId: Long? = null,
		spoiler: Boolean = false,
		timestampSec: Int? = null,
		pageNumber: Int? = null,
		imageUrl: String? = null,
		postKey: String? = null,
	): JSONObject {
		val payload = JSONObject().put("body", body.trim()).put("spoiler", spoiler)
		if (parentId != null) payload.put("parentId", parentId)
		if (timestampSec != null) payload.put("timestampSec", timestampSec)
		if (pageNumber != null) payload.put("pageNumber", pageNumber)
		if (!imageUrl.isNullOrBlank()) payload.put("imageUrl", imageUrl)
		return JSONObject(request("threads/$threadId/comments", "POST", payload, postKey))
	}

	fun uploadImage(bytes: ByteArray, mimeType: String = "image/jpeg"): String {
		val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
		val res = JSONObject(request("media/upload", "POST", JSONObject().put("dataBase64", b64).put("mimeType", mimeType)))
		return res.getString("url")
	}

	fun voteComment(commentId: Long, value: Int): JSONObject =
		JSONObject(request("comments/$commentId/vote", "PUT", JSONObject().put("value", value)))

	fun reactComment(commentId: Long, emoji: String): JSONObject =
		JSONObject(request("comments/$commentId/reactions", "PUT", JSONObject().put("emoji", emoji)))

	fun deleteComment(commentId: Long) {
		request("comments/$commentId", "DELETE")
	}

	fun getSocialFeed(cursor: String = "", limit: Int = 20): JSONObject {
		val path = "social/feed?limit=$limit" + if (cursor.isBlank()) "" else "&cursor=${Uri.encode(cursor)}"
		return JSONObject(request(path, "GET"))
	}

	fun postSocial(text: String, spoiler: Boolean = false, imageUrl: String? = null, postKey: String? = null): JSONObject {
		val payload = JSONObject().put("text", text.trim()).put("spoiler", spoiler)
		if (!imageUrl.isNullOrBlank()) payload.put("imageUrl", imageUrl)
		return JSONObject(request("social/posts", "POST", payload, postKey))
	}

	fun reactSocialPost(postId: Long, emoji: String): JSONObject =
		JSONObject(request("social/posts/$postId/reaction", "PUT", JSONObject().put("emoji", emoji)))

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
