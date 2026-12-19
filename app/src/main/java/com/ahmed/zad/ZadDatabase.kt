package com.ahmed.zad

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AccountEntity::class, TransactionEntity::class, DebtEntity::class,
        DebtPaymentEntity::class, SalaryConfirmationEntity::class,
        ObligationEntity::class, OccurrenceEntity::class,
        PlanEntity::class, AllocationEntity::class, BudgetEntity::class, CategoryEntity::class,
        MonthCloseEntity::class,
    ],
    version = 4,
    exportSchema = true
)
abstract class ZadDatabase : RoomDatabase() {

    abstract fun dao(): ZadDao

    companion object {
        @Volatile
        private var instance: ZadDatabase? = null

        fun get(context: Context): ZadDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ZadDatabase::class.java,
                    "zad.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { db ->
                    ZadBackground.observe(context.applicationContext, db)
                    instance = db
                }
            }

        fun closeInstance() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }
    }
}
