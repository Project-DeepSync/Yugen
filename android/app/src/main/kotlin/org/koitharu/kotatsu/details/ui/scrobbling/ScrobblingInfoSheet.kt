package org.koitharu.kotatsu.details.ui.scrobbling

import android.os.Bundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.*
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.activityViewModels
import coil3.ImageLoader
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.ui.sheet.BaseAdaptiveSheet
import org.koitharu.kotatsu.core.util.ext.consume
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.databinding.SheetScrobblingBinding
import org.koitharu.kotatsu.details.ui.DetailsViewModel
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingInfo
import org.koitharu.kotatsu.settings.compose.DropSauceTheme
import javax.inject.Inject

@AndroidEntryPoint
class ScrobblingInfoSheet : BaseAdaptiveSheet<SheetScrobblingBinding>() {

	@Inject
	lateinit var coil: ImageLoader

	private val viewModel by activityViewModels<DetailsViewModel>()
	private var scrobblerIndex: Int = -1

	private val bottomInset = mutableIntStateOf(0)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		scrobblerIndex = requireArguments().getInt(AppRouter.KEY_INDEX, scrobblerIndex)
	}

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): SheetScrobblingBinding {
		return SheetScrobblingBinding.inflate(inflater, container, false)
	}

	override fun onViewBindingCreated(binding: SheetScrobblingBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		binding.composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		binding.composeView.setContent {
			DropSauceTheme {
				val density = LocalDensity.current
				val scrobblings by viewModel.scrobblingInfo.collectAsState()
				var selected by remember { mutableStateOf(scrobblings.getOrNull(scrobblerIndex)) }
				val index = scrobblings.indexOfFirst { it.scrobbler == selected?.scrobbler && it.targetId == selected?.targetId }
				val info = scrobblings.getOrNull(index)
				var removal by remember { mutableIntStateOf(0) }
				var busy by remember { mutableStateOf(false) }
				var failure by remember { mutableStateOf<String?>(null) }
				if (selected != null && info == null) androidx.compose.runtime.LaunchedEffect(Unit) { dismissAllowingStateLoss() }
				if (info != null) {
					Column {
						val groups = scrobblings.progressGroups()
						val matching = groups.first { info in it }
						if (groups.size > 1) {
							val tabs = rememberLazyListState(initialFirstVisibleItemIndex = groups.indexOf(matching))
							LazyRow(
								state = tabs,
								contentPadding = PaddingValues(horizontal = 16.dp),
								horizontalArrangement = Arrangement.spacedBy(8.dp),
							) {
								items(groups.size) { position ->
									val group = groups[position]
									val names = group.joinToString(" · ") { getString(it.scrobbler.titleResId) }
									FilterChip(
										selected = group == matching,
										onClick = { if (group != matching) selected = group.first() },
										label = { Text("$names  ·  ${group.first().chapter}") },
										border = null,
										colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
									)
								}
							}
						}
						androidx.compose.runtime.key(info.scrobbler, info.targetId) {
							ScrobblingInfoContent(
								info = info,
								matching = matching,
								onSelectTracker = { selected = it },
								onManage = {
									viewModel.getMangaOrNull()?.let { manga ->
										dismiss()
										router.showScrobblingSelectorSheet(manga, null)
									}
								},
								imageLoader = coil,
								bottomInset = with(density) { bottomInset.intValue.toDp() },
								// Status is whatever the tracker last reported, so a rating change has to
								// carry it along or the update would clear it.
								onRatingChange = { rating ->
									viewModel.updateScrobbling(index, rating, info.status)
								},
								onStatusChange = { status ->
									viewModel.updateScrobbling(index, info.rating, status)
								},
								onProgressChange = { chapter ->
									viewModel.updateScrobblingProgress(matching, chapter)
								},
								onCoverClick = { router.openImage(url = info.coverUrl, source = null) },
								onOpenInBrowser = { openInBrowser(info) },
								onEdit = { editBinding(info) },
								onUnregister = { removal = 1; failure = null },
								anime = viewModel.isAnime(),
							)
						}
					}
					if (removal != 0) {
						val tracker = getString(info.scrobbler.titleResId)
						val remote = removal == 2
						fun submit() {
							if (busy) return
							busy = true
							isCancelable = false
							viewLifecycleOwner.lifecycleScope.launch {
								try {
									viewModel.unregisterScrobbling(info, remote)
									dismissAllowingStateLoss()
								} catch (e: kotlinx.coroutines.CancellationException) {
									throw e
								} catch (e: Exception) {
									failure = e.getDisplayMessage(resources).toString()
								} finally {
									busy = false
									isCancelable = true
								}
							}
						}
						AlertDialog(
							onDismissRequest = { if (!busy) removal = 0 },
							title = { Text(if (remote) "Remove from $tracker?" else "Manage $tracker link") },
							text = {
								androidx.compose.foundation.layout.Column {
									Text(if (remote) "Remove “${info.title}” and its progress from your $tracker account? This cannot be undone. Your Yugen history stays."
										else "Unlink “${info.title}” in Yugen and stop automatic linking. Your $tracker entry stays on your account.")
									if (!remote) FilledTonalButton(
										enabled = !busy, onClick = { removal = 2; failure = null },
										colors = ButtonDefaults.filledTonalButtonColors(
											containerColor = MaterialTheme.colorScheme.errorContainer,
											contentColor = MaterialTheme.colorScheme.onErrorContainer),
									) {
										Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_delete), null)
										Text("  Remove from $tracker…")
									}
									failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
								}
							},
							confirmButton = {
								Button(enabled = !busy, onClick = { submit() }, colors = ButtonDefaults.buttonColors(containerColor = if (remote) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)) {
									Text(if (busy) "Updating…" else if (remote) "Remove" else "Unlink",
										color = if (remote) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary)
								}
							},
							dismissButton = { TextButton(enabled = !busy, onClick = { removal = 0 }) { Text("Cancel") } },
						)
					}
				}
			}
		}
		// The sheet has nothing left to show once the binding is gone — including right after
		// unregistering from it.
		viewModel.scrobblingInfo.observe(viewLifecycleOwner) { scrobblings ->
			if (scrobblings.isEmpty()) {
				dismissAllowingStateLoss()
			}
		}
		viewModel.onError.observeEvent(viewLifecycleOwner) {
			Toast.makeText(binding.root.context, it.getDisplayMessage(binding.root.resources), Toast.LENGTH_SHORT)
				.show()
		}
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val typeMask = WindowInsetsCompat.Type.systemBars()
		bottomInset.intValue = insets.getInsets(typeMask).bottom
		return insets.consume(v, typeMask, bottom = true)
	}

	private fun openInBrowser(info: ScrobblingInfo) {
		if (!router.openExternalBrowser(info.externalUrl, getString(R.string.open_in_browser))) {
			Snackbar.make(
				viewBinding?.root ?: return,
				R.string.operation_not_supported,
				Snackbar.LENGTH_SHORT,
			).show()
		}
	}

	private fun editBinding(info: ScrobblingInfo) {
		val manga = viewModel.manga.value ?: return
		// Handed to the activity: this fragment is about to be gone and its own router would have
		// no fragment manager left to show the selector with.
		activity?.router?.showScrobblingSelectorSheet(manga, info.scrobbler)
		dismiss()
	}
}
