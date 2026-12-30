package org.koitharu.kotatsu.anime

internal fun showVideoCategory(context: android.content.Context, title: String, tv: Boolean, video: Boolean, select: (Int) -> Unit) {
	com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
		.setTitle(title)
		.setSingleChoiceItems(arrayOf("Anime", "TV & Movies", "Video platform · Anime", "Video platform · TV & Movies"),
			(if (video) 2 else 0) + (if (tv) 1 else 0)) { dialog, index ->
			select(index)
			dialog.dismiss()
		}.show()
}
