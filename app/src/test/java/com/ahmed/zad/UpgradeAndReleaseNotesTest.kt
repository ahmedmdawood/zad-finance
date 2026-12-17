package com.ahmed.zad

import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpgradeAndReleaseNotesTest {
    @get:Rule val compose = createComposeRule()

    @Test fun migrationOpensTheActualV2SchemaAndPreservesLedgerRows() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val name = "migration-test.db"
        val file = app.getDatabasePath(name)
        checkNotNull(file.parentFile).mkdirs()
        val schema = checkNotNull(javaClass.getResourceAsStream("/zad-v2-schema.sql")).bufferedReader().use { it.readText() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            for (statement in schema.split(';').map { it.trim() }.filter { it.isNotEmpty() }) old.execSQL(statement)
            old.execSQL("INSERT INTO accounts (id,name,type,openingPiasters,createdAt) VALUES(9,'cash','CASH',70000,1)")
            old.execSQL("INSERT INTO transactions (id,type,amountPiasters,accountId,category,note,createdAt) VALUES(8,'DEBT_GIVEN',20000,9,'other','legacy',1)")
            old.execSQL("INSERT INTO debts (id,person,direction,principalPiasters,remainingPiasters,settled,createdAt) VALUES(6,'legacy','LENT',20000,15000,0,1)")
            old.execSQL("INSERT INTO debt_payments (id,debtId,amountPiasters,createdAt) VALUES(7,6,5000,2)")
            old.version = 2
        }
        val db = Room.databaseBuilder(app, ZadDatabase::class.java, name).addMigrations(MIGRATION_2_3, MIGRATION_3_4).build()
        try {
            val dao = db.dao()
            val debt = checkNotNull(dao.debtById(6L))
            val payment = checkNotNull(dao.debtPaymentById(7L))
            assertEquals(15000L, debt.remainingPiasters)
            assertFalse(debt.cashLinkKnown)
            assertNull(debt.cashTransactionId)
            assertEquals(5000L, payment.amountPiasters)
            assertFalse(payment.cashLinkKnown)
            assertNull(payment.cashTransactionId)
            assertEquals(50000L, accountBalance(dao.accountsFlow().first().single(), dao.transactionsFlow().first()))
        } finally { db.close(); app.deleteDatabase(name) }
    }

    @Test fun releaseNotesAutoOnlyAfterUpgradeAndTheDialogHasOneAction() {
        assertEquals(listOf(19L), newReleaseNotes(19, 18, true).map { it.code })
        assertEquals(listOf(19L, 18L), newReleaseNotes(19, 17, true).map { it.code })
        assertTrue(newReleaseNotes(18, 0, false).isEmpty())
        assertTrue(newReleaseNotes(18, 18, true).isEmpty())
        assertEquals(listOf(18L), newReleaseNotes(18, 17, true).map { it.code })
        assertEquals(listOf(18L), newReleaseNotes(18, 0, true).map { it.code })
        assertEquals(listOf(18L, 17L), newReleaseNotes(18, 16, true).map { it.code })
        var done = false
        compose.setContent { ZadAppTheme("amethyst", 0) { WhatsNewDialog(newReleaseNotes(18, 17, true)) { done = true } } }
        compose.onNodeWithText("الجديد في زاد").assertIsDisplayed()
        compose.onNodeWithText("إصدار ٢٫٠٫٦").assertIsDisplayed()
        val evidence = File("build/test-evidence/whats-new.png")
        evidence.parentFile?.mkdirs()
        compose.runOnIdle {
            val dialog = checkNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog())
            screenshotOfView(checkNotNull(dialog.window).decorView, evidence)
        }
        compose.onNodeWithText("تمام").performClick()
        assertTrue(done)
    }
}

internal fun screenshotOfView(view: android.view.View, file: File) {
    val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
    view.draw(android.graphics.Canvas(bitmap))
    file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
}
