package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration40To41 : Migration(40, 41) {
	override fun migrate(db: SupportSQLiteDatabase) {
		db.execSQL("ALTER TABLE suggestions ADD COLUMN type TEXT NOT NULL DEFAULT 'Similarity'")
	}
}
