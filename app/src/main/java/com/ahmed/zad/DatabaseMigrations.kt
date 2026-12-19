package com.ahmed.zad

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN hidden INTEGER NOT NULL DEFAULT 0")
    }
}

/** v4: stored month closes, so a closed month keeps its comparison forever. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `month_closes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`closedAt` INTEGER NOT NULL, `periodStart` INTEGER NOT NULL, `periodEnd` INTEGER NOT NULL, " +
                "`label` TEXT NOT NULL, `totalPiasters` INTEGER NOT NULL, `budgetPiasters` INTEGER NOT NULL, " +
                "`linesJson` TEXT NOT NULL, `compareJson` TEXT NOT NULL)"
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE debts ADD COLUMN cashTransactionId INTEGER")
        db.execSQL("ALTER TABLE debts ADD COLUMN cashLinkKnown INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE debt_payments ADD COLUMN cashTransactionId INTEGER")
        db.execSQL("ALTER TABLE debt_payments ADD COLUMN cashLinkKnown INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE debt_payments ADD COLUMN expression TEXT")
    }
}
