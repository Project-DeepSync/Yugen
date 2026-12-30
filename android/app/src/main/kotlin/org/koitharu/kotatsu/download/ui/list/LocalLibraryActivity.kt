package org.koitharu.kotatsu.download.ui.list

import android.os.Bundle
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.material.appbar.AppBarLayout
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.local.ui.LocalListFragment
import org.koitharu.kotatsu.settings.compose.DropSauceTheme

/** Favourites entry only. Download notifications continue to target DownloadsActivity. */
@AndroidEntryPoint
class LocalLibraryActivity : DownloadsActivity() {
	override val standaloneDownloads = false
	private var queue by mutableStateOf(false)
	private val queueMenu by lazy { DownloadsMenuProvider(this, viewModel) }

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		with(viewBinding) {
			collapsingToolbarLayout.isTitleEnabled = false
			collapsingToolbarLayout.updateLayoutParams<AppBarLayout.LayoutParams> {
				height = toolbar.layoutParams.height
				scrollFlags = 0
			}
			supportActionBar?.title = getString(R.string.local_library_title)
			localTabs.isVisible = true
			localTabs.setContent {
				DropSauceTheme {
					val items by viewModel.items.collectAsStateWithLifecycle()
					val pending = items.count { it is DownloadItemModel && !it.workState.isFinished }
					LocalTabs(queue, pending, ::selectTab)
				}
			}
		}
		selectTab(savedInstanceState?.getBoolean(QUEUE) == true)
	}

	private fun selectTab(showQueue: Boolean) {
		val manager = supportFragmentManager
		if (manager.isStateSaved) return
		actionModeDelegate.finishActionMode()
		viewBinding.toolbar.collapseActionView()
		val local = manager.findFragmentById(R.id.local_content)
		if (!showQueue && queue) removeMenuProvider(queueMenu)
		manager.commitNow {
			if (local == null && !showQueue) {
				add(R.id.local_content, LocalListFragment())
			} else if (local != null) {
				// Local list menu providers are registered only while resumed.
				setMaxLifecycle(local, if (showQueue) Lifecycle.State.STARTED else Lifecycle.State.RESUMED)
			}
		}
		if (showQueue && !queue) addMenuProvider(queueMenu)
		queue = showQueue
		viewBinding.recyclerView.isVisible = showQueue
		viewBinding.localContent.isVisible = !showQueue
	}

	override fun onSaveInstanceState(outState: Bundle) {
		outState.putBoolean(QUEUE, queue)
		super.onSaveInstanceState(outState)
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
		viewBinding.localContent.updatePadding(left = bars.left, right = bars.right, bottom = bars.bottom)
		return super.onApplyWindowInsets(v, insets)
	}

	private companion object {
		const val QUEUE = "local.queue"
	}
}

@Composable
private fun LocalTabs(queue: Boolean, pending: Int, select: (Boolean) -> Unit) {
	val colors = MaterialTheme.colorScheme
	Row(
		Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)
			.clip(CircleShape).background(colors.onSurface.copy(alpha = .06f))
			.padding(4.dp).selectableGroup(),
	) {
		for (downloads in listOf(false, true)) {
			val active = downloads == queue
			val fill by animateColorAsState(
				if (active) colors.primary else colors.primary.copy(alpha = 0f), label = "Tab background",
			)
			val ink by animateColorAsState(
				if (active) colors.onPrimary else colors.onSurfaceVariant, label = "Tab content",
			)
			Row(
				Modifier.weight(1f).clip(CircleShape).background(fill)
					.selectable(active, role = Role.Tab) { if (!active) select(downloads) }
					.heightIn(min = 48.dp).padding(horizontal = 8.dp),
				horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Icon(
					painterResource(if (downloads) R.drawable.ic_download else R.drawable.ic_pk_lucide_local),
					null, Modifier.size(18.dp), tint = ink,
				)
				Text(
					stringResource(if (downloads) R.string.downloads else R.string.on_device),
					Modifier.weight(1f, fill = false), color = ink, style = MaterialTheme.typography.labelLarge,
					fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
				)
				if (downloads && pending > 0) {
					Text(
						pending.toString(), Modifier.background(ink.copy(alpha = .14f), CircleShape)
							.padding(horizontal = 6.dp, vertical = 2.dp),
						color = ink, style = MaterialTheme.typography.labelSmall,
					)
				}
			}
		}
	}
}
