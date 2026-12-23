package org.koitharu.kotatsu.community

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** Handles OAuth deep-link callbacks (yugen://auth/callback?token=...&pseudo=...&provider=...). */
class CommunityAuthActivity : AppCompatActivity() {

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val uri = intent?.data
		val token = uri?.getQueryParameter("token").orEmpty()
		val pseudo = uri?.getQueryParameter("pseudo").orEmpty().ifBlank { "Reader" }
		val provider = uri?.getQueryParameter("provider").orEmpty().ifBlank { "oauth" }
		val avatarUrl = uri?.getQueryParameter("avatarUrl").orEmpty()
		if (token.isNotBlank()) {
			val server = CommunityPrefs.serverUrl(this)
			lifecycleScope.launch {
				CommunityPrefs.saveSession(
					this@CommunityAuthActivity,
					CommunitySession(server = server, name = pseudo, token = token, provider = provider, avatarUrl = avatarUrl),
				)
				Toast.makeText(this@CommunityAuthActivity, "Signed in as $pseudo ($provider)", Toast.LENGTH_SHORT).show()
				finish()
			}
		} else {
			Toast.makeText(this, "Sign-in cancelled or failed.", Toast.LENGTH_SHORT).show()
			finish()
		}
	}
}
