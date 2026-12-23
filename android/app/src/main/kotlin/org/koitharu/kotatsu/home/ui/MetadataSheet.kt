package org.koitharu.kotatsu.home.ui

import android.content.Context
import com.google.android.material.materialswitch.MaterialSwitch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.home.ui.model.HomeMetadata
import org.koitharu.kotatsu.home.ui.model.HomeMode

object MetadataSheet {

	class State(
		val mode: HomeMode,
		val providers: List<HomeMetadata>,
		val provider: HomeMetadata,
		val catalogue: Boolean,
		val catalogueSourceTitle: String?,
		/** Covers and info on a title's page come from the tracker (true) or from the source (false). */
		val fromTracker: Boolean = true,
	)

	fun show(
		context: Context,
		state: State,
		onProvider: (HomeMetadata) -> Unit,
		onCatalogue: (Boolean) -> Unit,
		onPickSource: () -> Unit,
		onFromTracker: (Boolean) -> Unit = {},
	) {
		val mode = when (state.mode) {
			HomeMode.ANIME -> if (state.providers == listOf(HomeMetadata.SIMKL)) R.string.ds_mode_tv_movies else R.string.ds_mode_anime
			HomeMode.NOVEL -> R.string.ds_mode_novel
			HomeMode.MANGA -> R.string.ds_mode_manga
		}
		with(YugenPreferencesSheet.Sheet(context, context.getString(R.string.ds_metadata_sheet_title, context.getString(mode)))) {
			state.providers.forEach { provider ->
				val active = !state.catalogue && provider == state.provider
				card(
					icon = when (provider) {
						HomeMetadata.ANILIST -> R.drawable.ic_anilist
						HomeMetadata.MAL -> R.drawable.ic_mal
						HomeMetadata.SIMKL -> R.drawable.ic_simkl
						else -> R.drawable.ic_mangabaka
					},
					accent = if (active) ui.primary else ui.onSurfaceVariant,
					title = context.getString(provider.titleRes),
					subtitle = context.getString(
						when (provider) {
							HomeMetadata.ANILIST -> R.string.ds_meta_anilist_desc
							HomeMetadata.MAL -> R.string.ds_meta_mal_desc
							HomeMetadata.SIMKL -> R.string.ds_meta_simkl_desc
							else -> R.string.ds_meta_mangabaka_desc
						},
					),
					trailing = ui.text(if (active) "✓" else "›", 20f, if (active) ui.primary else ui.onSurfaceVariant),
				) { onProvider(provider); dialog.dismiss() }
			}
			val covers = MaterialSwitch(context).apply {
				isChecked = state.fromTracker
				setOnCheckedChangeListener { _, checked -> onFromTracker(checked) }
			}
			card(R.drawable.ic_images, title = context.getString(R.string.ds_cover_from_tracker),
				subtitle = context.getString(R.string.ds_cover_from_tracker_desc), trailing = covers) { covers.toggle() }
			val catalogue = MaterialSwitch(context).apply {
				isChecked = state.catalogue
				setOnCheckedChangeListener { _, enabled ->
					onCatalogue(enabled)
					dialog.dismiss()
				}
			}
			card(R.drawable.ic_manga_source, title = context.getString(R.string.ds_source_catalogue),
				subtitle = context.getString(R.string.ds_source_catalogue_desc), trailing = catalogue) { catalogue.toggle() }
			if (state.catalogue) card(R.drawable.ic_chevron_right, title = context.getString(R.string.ds_catalogue_source),
				subtitle = state.catalogueSourceTitle ?: context.getString(R.string.ds_all_sources),
				trailing = ui.text("›", 20f, ui.primary)) { dialog.dismiss(); onPickSource() }
			open()
		}
	}
}
