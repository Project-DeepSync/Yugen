package org.koitharu.kotatsu.privacy

import android.content.Context
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.sync.backend.SecretStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class ActiveLibrary

@Singleton
class PrivateSpace @Inject constructor(
	@ApplicationContext context: Context,
	val normal: MangaDatabase,
	private val settings: AppSettings,
	private val secrets: SecretStore,
) {
	val library by lazy { MangaDatabase(context, context.noBackupFilesDir.resolve("private-library.db").absolutePath) }
	val active get() = if (settings.inPrivateSpace) library else normal

	private fun derive(pin: String, salt: ByteArray): ByteArray {
		val spec = PBEKeySpec(pin.toCharArray(), salt, 600_000, 256)
		return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
		finally { spec.clearPassword() }
	}

	val hasStoredPins get() = settings.suspendedPrivateSpace || secrets.get("space_pins") != null

	/** Keep the existing 88-byte format so both PINs from previous releases still work. */
	fun enable(current: String, privatePin: String): Boolean {
		check(!settings.hasPrivateSpace && !settings.inPrivateSpace)
		if (!settings.isAppProtectionEnabled || !settings.verifyAppPassword(current)) return false
		require(current != privatePin && privatePin.matches(Regex("[0-9]{6,24}")))
		if (hasStoredPins && checkPin(privatePin) != true) return false
		val salt = ByteArray(24).also(SecureRandom()::nextBytes)
		val record = salt + derive(current, salt) + derive(privatePin, salt)
		secrets.set("space_pins", Base64.encodeToString(record, Base64.NO_WRAP))
		settings.enableSpaces()
		return true
	}

	fun disable(current: String, privatePin: String): Boolean {
		check(settings.hasPrivateSpace && !settings.inPrivateSpace)
		if (checkPin(current) != false || checkPin(privatePin) != true) return false
		settings.disableSpaces(current)
		return true
	}

	fun changePrivatePin(current: String, replacement: String): Boolean {
		check(settings.hasPrivateSpace && settings.inPrivateSpace)
		if (checkPin(current) != true || checkPin(replacement) != null) return false
		require(replacement.matches(Regex("[0-9]{6,24}")))
		val record = Base64.decode(requireNotNull(secrets.get("space_pins")), Base64.NO_WRAP)
		val updated = record.copyOfRange(0, 56) + derive(replacement, record.copyOfRange(0, 24))
		secrets.set("space_pins", Base64.encodeToString(updated, Base64.NO_WRAP))
		return true
	}

	/** Null means neither PIN matched. The selection never survives process death. */
	fun checkPin(pin: String): Boolean? {
		val record = Base64.decode(secrets.get("space_pins") ?: return null, Base64.NO_WRAP)
		if (record.size != 88) return null
		val value = derive(pin, record.copyOfRange(0, 24))
		val normalMatch = MessageDigest.isEqual(value, record.copyOfRange(24, 56))
		val privateMatch = MessageDigest.isEqual(value, record.copyOfRange(56, 88))
		return when {
			privateMatch -> true
			normalMatch -> false
			else -> null
		}
	}
}
