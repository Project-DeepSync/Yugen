package org.koitharu.kotatsu.scrobbling.common.ui

import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.dialog.ExpressiveDialogCard
import org.koitharu.kotatsu.core.ui.dialog.showComposeDialog
import org.koitharu.kotatsu.core.ui.dialog.showConfirmDialog
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.common.domain.ExportTrackerLibrary
import org.koitharu.kotatsu.scrobbling.common.domain.model.TrackerReadingEntry

internal fun DialogFragment.showLibraryExport(
    exporter: ExportTrackerLibrary, name: String,
    all: List<List<TrackerReadingEntry>>, visible: List<List<TrackerReadingEntry>>,
) {
    fun start(groups: List<List<TrackerReadingEntry>>) {
        var index by mutableIntStateOf(0)
        var label by mutableStateOf("Finding matches…")
        var result by mutableStateOf<String?>(null)
        val job = viewLifecycleOwner.lifecycleScope.launch {
            result = runCatchingCancellable {
                exporter.run(groups) { i, title -> index = i; label = title }
            }.getOrElse { "Import stopped. Saved titles are safe. You can retry." }
        }
        val dialog = showComposeDialog(requireContext(), cancelable = false) { dismiss ->
            ExpressiveDialogCard(icon = null,
                title = if (result == null) "Importing ${index + 1} of ${groups.size}" else "Import report",
                message = result ?: label,
                footer = {
                    Button(onClick = { job.cancel(); dismiss() }) {
                        Text(if (result == null) "Stop and keep saved titles" else "Done")
                    }
                },
            ) {
                if (result == null) LinearProgressIndicator(progress = { index.toFloat() / groups.size })
            }
        }
        job.invokeOnCompletion { if (it != null) dialog.dismiss() }
    }
    val filtered = visible.isNotEmpty() && visible.size != all.size
    showConfirmDialog(requireContext(), R.drawable.ic_download, "Import $name to Favourites",
        "Match this tab with enabled sources. Existing titles keep their categories and progress only advances. New matches go into Tracker categories. No changes are sent to your trackers.",
        confirmLabel = "All (${all.size})",
        secondaryLabel = if (filtered) "Filtered (${visible.size})" else null,
        onSecondary = if (filtered) ({ start(visible) }) else null,
    ) { start(all) }
}
