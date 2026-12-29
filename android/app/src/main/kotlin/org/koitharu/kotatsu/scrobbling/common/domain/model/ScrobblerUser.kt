package org.koitharu.kotatsu.scrobbling.common.domain.model

data class ScrobblerUser(
	val id: Long,
	val nickname: String,
	val avatar: String?,
	val service: ScrobblerService,
	/** Profile banner image, when the service has one (AniList). */
	val banner: String? = null,
)
