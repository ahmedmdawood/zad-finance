package com.ahmed.zad

import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Upgrade test for the local database.
 *
 * ZAD stores the user's whole financial history on the device and has no cloud
 * copy, so a broken ALTER TABLE on upgrade is the one bug that loses everything.
 * This builds a real version-1 database with realistic rows, runs the whole
 * migration chain 1 -> 2 -> 3 -> 4, and then checks two things:
 *
 *  1. Room's own schema validation passes for version 4 (runMigrationsAndValidate).
 *  2. The money is still exact to the piaster, and every link between a debt, its
 *     payments, its cash transaction, an obligation occurrence and its transaction
 *     survived, along with the new columns' defaults.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val dbName = "zad-migration-test.db"
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @get:Rule
    val helper = MigrationTestHelper(instrumentation, ZadDatabase::class.java)

    @After
    fun cleanUp() {
        context.deleteDatabase(dbName)
    }

    /** The schema exactly as version 1 shipped it: no hidden flag, no cash links, no month closes. */
    private fun createVersionOneDatabase() {
        context.deleteDatabase(dbName)
        val file = context.getDatabasePath(dbName)
        file.parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        db.beginTransaction()
        try {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `type` TEXT NOT NULL, `openingPiasters` INTEGER NOT NULL, " +
                    "`openingExpression` TEXT, `creditLimitPiasters` INTEGER, `creditLimitExpression` TEXT, " +
                    "`createdAt` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`type` TEXT NOT NULL, `amountPiasters` INTEGER NOT NULL, `amountExpression` TEXT, " +
                    "`accountId` INTEGER NOT NULL, `toAccountId` INTEGER, `planId` INTEGER, `category` TEXT NOT NULL, " +
                    "`receiptPath` TEXT, `deletedAt` INTEGER, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `debts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`person` TEXT NOT NULL, `direction` TEXT NOT NULL, `principalPiasters` INTEGER NOT NULL, " +
                    "`remainingPiasters` INTEGER NOT NULL, `expression` TEXT, `settled` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `debt_payments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`debtId` INTEGER NOT NULL, `amountPiasters` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `salary_confirmations` (`monthKey` TEXT NOT NULL, " +
                    "`transactionId` INTEGER NOT NULL, `amountPiasters` INTEGER NOT NULL, `expression` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`monthKey`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `recurring_obligations` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`title` TEXT NOT NULL, `amountPiasters` INTEGER NOT NULL, `expression` TEXT, `cycle` TEXT NOT NULL, " +
                    "`customIntervalDays` INTEGER, `startDate` INTEGER NOT NULL, `active` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `obligation_occurrences` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`obligationId` INTEGER NOT NULL, `dueDate` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                    "`paidTransactionId` INTEGER, `paidAmountPiasters` INTEGER)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `financial_plans` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `targetPiasters` INTEGER NOT NULL, `targetExpression` TEXT, " +
                    "`status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `custom_categories` (`name` TEXT NOT NULL, `icon` TEXT NOT NULL, " +
                    "`colorHex` TEXT NOT NULL, PRIMARY KEY(`name`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `category_budgets` (`category` TEXT NOT NULL, " +
                    "`limitPiasters` INTEGER NOT NULL, `expression` TEXT, PRIMARY KEY(`category`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `plan_allocation_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`planId` INTEGER NOT NULL, `amountPiasters` INTEGER NOT NULL, `expression` TEXT, " +
                    "`kind` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
            )

            // Realistic rows, including an amount whose piasters matter.
            db.execSQL(
                "INSERT INTO accounts (id, name, type, openingPiasters, openingExpression, creditLimitPiasters, " +
                    "creditLimitExpression, createdAt) VALUES (1, 'محفظة', 'CASH', 600000, '6000', NULL, NULL, 1000)"
            )
            db.execSQL(
                "INSERT INTO accounts (id, name, type, openingPiasters, openingExpression, creditLimitPiasters, " +
                    "creditLimitExpression, createdAt) VALUES (2, 'بنك', 'BANK', 1250050, '12500.50', NULL, NULL, 1001)"
            )
            db.execSQL(
                "INSERT INTO transactions (id, type, amountPiasters, amountExpression, accountId, toAccountId, planId, " +
                    "category, receiptPath, deletedAt, note, createdAt) VALUES " +
                    "(1, 'EXPENSE', 1234567, '12345.67', 1, NULL, 1, 'طعام', NULL, NULL, 'غدا', 2000)"
            )
            db.execSQL(
                "INSERT INTO transactions (id, type, amountPiasters, amountExpression, accountId, toAccountId, planId, " +
                    "category, receiptPath, deletedAt, note, createdAt) VALUES " +
                    "(2, 'INCOME', 987654321, '9876543.21', 2, NULL, NULL, 'مرتب', NULL, NULL, 'مرتب الشهر', 2001)"
            )
            db.execSQL(
                "INSERT INTO debts (id, person, direction, principalPiasters, remainingPiasters, expression, settled, " +
                    "createdAt) VALUES (1, 'صديق', 'LENT', 500000, 350000, '5000', 0, 3000)"
            )
            db.execSQL(
                "INSERT INTO debt_payments (id, debtId, amountPiasters, createdAt) VALUES (1, 1, 150000, 3001)"
            )
            db.execSQL(
                "INSERT INTO salary_confirmations (monthKey, transactionId, amountPiasters, expression, createdAt) " +
                    "VALUES ('2026-11', 2, 987654321, '9876543.21', 2001)"
            )
            db.execSQL(
                "INSERT INTO recurring_obligations (id, title, amountPiasters, expression, cycle, customIntervalDays, " +
                    "startDate, active, createdAt) VALUES (1, 'نت', 30000, '300', 'MONTHLY', NULL, 4000, 1, 4000)"
            )
            db.execSQL(
                "INSERT INTO obligation_occurrences (id, obligationId, dueDate, status, paidTransactionId, " +
                    "paidAmountPiasters) VALUES (1, 1, 4000, 'PAID', 1, 1234567)"
            )
            db.execSQL(
                "INSERT INTO financial_plans (id, name, targetPiasters, targetExpression, status, createdAt) " +
                    "VALUES (1, 'لابتوب', 5000000, '50000', 'ACTIVE', 5000)"
            )
            db.execSQL(
                "INSERT INTO plan_allocation_history (id, planId, amountPiasters, expression, kind, createdAt) " +
                    "VALUES (1, 1, 250000, '2500', 'ALLOCATE', 5001)"
            )
            db.execSQL(
                "INSERT INTO custom_categories (name, icon, colorHex) VALUES ('قهوة', '☕', '#6F4E37')"
            )
            db.execSQL(
                "INSERT INTO category_budgets (category, limitPiasters, expression) VALUES ('طعام', 200000, '2000')"
            )
            // A raw SQLiteDatabase starts at user_version 0; Room only runs the
            // migrations when the file already reports version 1.
            db.version = 1
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            db.close()
        }
    }

    @Test
    fun upgradeFromVersionOneKeepsEveryPiasterAndLink() {
        createVersionOneDatabase()

        val migrated = helper.runMigrationsAndValidate(
            dbName, 4, true, MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4,
        )

        fun long(sql: String): Long = migrated.query(sql).use { c ->
            assertTrue("no row for: $sql", c.moveToFirst())
            c.getLong(0)
        }
        fun isNull(sql: String): Boolean = migrated.query(sql).use { c ->
            assertTrue("no row for: $sql", c.moveToFirst())
            c.isNull(0)
        }
        fun count(sql: String): Int = migrated.query(sql).use { c ->
            assertTrue(c.moveToFirst()); c.getInt(0)
        }

        // Money is exact to the piaster, including the largest ledger value.
        assertEquals(1234567L, long("SELECT amountPiasters FROM transactions WHERE id = 1"))
        assertEquals(987654321L, long("SELECT amountPiasters FROM transactions WHERE id = 2"))
        assertEquals(1250050L, long("SELECT openingPiasters FROM accounts WHERE id = 2"))

        // Links between debts, payments and their cash transactions.
        assertEquals(350000L, long("SELECT remainingPiasters FROM debts WHERE id = 1"))
        assertEquals(1L, long("SELECT debtId FROM debt_payments WHERE id = 1"))
        assertEquals(150000L, long("SELECT amountPiasters FROM debt_payments WHERE id = 1"))
        assertTrue("cash link must start unknown, not guessed", isNull("SELECT cashTransactionId FROM debt_payments WHERE id = 1"))
        assertEquals(0L, long("SELECT cashLinkKnown FROM debt_payments WHERE id = 1"))
        assertEquals(0L, long("SELECT cashLinkKnown FROM debts WHERE id = 1"))

        // Obligations keep the transaction they were paid with.
        assertEquals(1L, long("SELECT paidTransactionId FROM obligation_occurrences WHERE id = 1"))
        assertEquals(1234567L, long("SELECT paidAmountPiasters FROM obligation_occurrences WHERE id = 1"))
        assertEquals(1L, long("SELECT obligationId FROM obligation_occurrences WHERE id = 1"))

        // Plans, allocations, categories and budgets survive untouched.
        assertEquals(5000000L, long("SELECT targetPiasters FROM financial_plans WHERE id = 1"))
        assertEquals(250000L, long("SELECT amountPiasters FROM plan_allocation_history WHERE id = 1"))
        assertEquals(1L, long("SELECT planId FROM plan_allocation_history WHERE id = 1"))
        assertEquals(200000L, long("SELECT limitPiasters FROM category_budgets WHERE category = 'طعام'"))
        assertEquals(1, count("SELECT COUNT(*) FROM custom_categories WHERE name = 'قهوة'"))

        // The new column defaults to visible, and the new table starts empty.
        assertEquals(0L, long("SELECT hidden FROM transactions WHERE id = 1"))
        assertEquals(0, count("SELECT COUNT(*) FROM month_closes"))

        // Nothing was silently duplicated on the way up.
        assertEquals(2, count("SELECT COUNT(*) FROM transactions"))
        assertEquals(1, count("SELECT COUNT(*) FROM debt_payments"))

        migrated.close()
    }
}
