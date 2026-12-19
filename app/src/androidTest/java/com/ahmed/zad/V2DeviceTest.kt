package com.ahmed.zad

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.YearMonth
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider

@RunWith(AndroidJUnit4::class)
class V2DeviceTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun expense(amount: Long = 12345L) = TransactionEntity(type = "EXPENSE", amountPiasters = amount, accountId = 1L, note = "اختبار التصدير")
    private fun evidence(name: String) = File(app.getExternalFilesDir(null), "test-evidence/$name").also { it.parentFile.mkdirs() }
    @Before fun resetDb() {
        ZadDatabase.closeInstance()
        app.deleteDatabase("zad.db")
        File(app.filesDir, "notes.json").delete()
        app.getSharedPreferences("zad_prefs", 0).edit().clear().commit()
        // UiAutomation.grantRuntimePermission only exists from API 28; on Android 8
        // the same grant goes through the shell, which keeps the oldest leg of the
        // test matrix usable.
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            instrumentation.uiAutomation.grantRuntimePermission(
                app.packageName, android.Manifest.permission.READ_MEDIA_IMAGES,
            )
        } else {
            instrumentation.uiAutomation
                .executeShellCommand("pm grant ${app.packageName} android.permission.READ_EXTERNAL_STORAGE")
                .close()
        }
    }
    @After fun closeDb() { ZadDatabase.closeInstance() }

    @Test fun overspendDecisionAndNegativeBalance() {
        assertTrue(shouldWarnOverspend("EXPENSE", 600001, 600000))
        assertFalse(shouldWarnOverspend("EXPENSE", 600000, 600000))
        assertFalse(shouldWarnOverspend("INCOME", 900000, 0))
        assertTrue(shouldWarnOverspend("EXPENSE", 1, -100))
        val a = AccountEntity(id = 1, name = "محفظة", type = "CASH", openingPiasters = 600000)
        assertEquals(-1L, accountBalance(a, listOf(expense(600001))))
    }
    @Test fun csvActuallyWritesUtf8File() {
        val file = evidence("sample.csv")
        val now = YearMonth.now()
        exportMonthCsv(app, Uri.fromFile(file), listOf(expense()), emptyList(), now.year, now.monthValue)
        assertTrue(file.length() > 50)
        val text = file.readText(Charsets.UTF_8)
        assertTrue(text.startsWith("\uFEFF"))
        assertTrue(text.contains("123.45"))
        assertTrue(text.contains("اختبار التصدير"))
    }
    @Test fun pdfActuallyWritesDocument() {
        val file = evidence("sample.pdf")
        generateMonthlyReport(app, Uri.fromFile(file), listOf(expense()), EXPENSE_CATEGORIES)
        assertTrue(file.length() > 100)
        // InputStream.readNBytes is Java 9 / API 33; Android 8 has no such method.
        assertEquals("%PDF", file.inputStream().use {
            val header = ByteArray(4)
            it.read(header)
            String(header, Charsets.US_ASCII)
        })
    }
    @Test fun changingPhotoUpdatesRevisionAndPixels() {
        val vm = MainViewModel(app)
        fun save(color: Int, expected: Long) {
            val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            image.eraseColor(color)
            val bytes = ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            vm.saveUserPhoto(ByteArrayInputStream(bytes))
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (vm.userPhotoRevision.value < expected && System.nanoTime() < until) Thread.sleep(20)
            assertEquals(expected, vm.userPhotoRevision.value)
            assertTrue(vm.userPhotoSet.value)
        }
        save(Color.RED, 1)
        save(Color.BLUE, 2)
        val current = android.graphics.BitmapFactory.decodeFile(File(app.filesDir, "user_photo.jpg").absolutePath)
        assertTrue(Color.blue(current.getPixel(32, 32)) > 200)
    }
    @Test fun fullLogScreenRendersAndHasManagement() {
        val dao = ZadDatabase.get(app).dao()
        runBlocking {
            dao.insertAccount(AccountEntity(id = 1, name = "المحفظة", type = "CASH", openingPiasters = 600000))
            dao.insertTransaction(expense())
        }
        val vm = MainViewModel(app)
        compose.setContent { ZadAppTheme("gold", 1) { androidx.compose.material3.Surface { FullLogScreen(vm) } } }
        compose.waitUntil(10000) { compose.onAllNodesWithText("اختبار التصدير").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("إخفاء بكلمة مرور").assertExists()
        compose.onNodeWithText("تعديل").assertExists()
        compose.onNodeWithText("حذف").assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, evidence("full-log.png").outputStream())
    }
    @Test fun settingsGroupsStartClosedAndOpenOnTap() {
        val vm = MainViewModel(app)
        compose.setContent { ZadAppTheme("gold", 1) { androidx.compose.material3.Surface { SettingsTab(vm) } } }
        compose.onNodeWithText("الحساب").assertExists()
        compose.onNodeWithText("حفظ الاسم").assertDoesNotExist()
        compose.onNodeWithText("الحساب").performClick()
        compose.onNodeWithText("حفظ الاسم").assertExists()
        compose.onNodeWithText("اختيار صورة").performScrollTo().performClick()
        compose.onNodeWithText("اختار صورة").assertExists()
        compose.onNodeWithText("إلغاء").performClick()
        compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, evidence("settings-account.png").outputStream())
        compose.onNodeWithText("الحساب").performClick()
        compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, evidence("settings-closed.png").outputStream())
    }

    @Test fun pinnedNotesAppearInHomeStrip() {
        File(app.filesDir, "notes.json").delete()
        val vm = MainViewModel(app)
        vm.addNote("اول ملاحظة مثبتة للاختبار")
        Thread.sleep(5)
        vm.addNote("تاني ملاحظة مثبتة للاختبار")
        vm.notes.value.forEach { vm.toggleNotePin(it.id) }
        compose.setContent { ZadAppTheme("gold", 1) { androidx.compose.material3.Surface { BankHeroCard(vm, "أحمد", false, false) } } }
        compose.waitUntil(10000) { compose.onAllNodesWithText("تاني ملاحظة مثبتة للاختبار").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("+1").assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, evidence("home-pinned-strip.png").outputStream())
        compose.onNodeWithText("تاني ملاحظة مثبتة للاختبار").performClick()
        compose.onNodeWithText("الملاحظات المثبتة").assertExists()
        compose.onNodeWithText("اول ملاحظة مثبتة للاختبار").assertExists()
        compose.onNodeWithText("فتح الملاحظات").assertExists()
        compose.onNodeWithText("إغلاق").performClick()
        compose.onNodeWithText("الملاحظات المثبتة").assertDoesNotExist()
    }
    @Test fun accountDeleteRetainsHistoryAndOtherTransferBalance() {
        val dao = ZadDatabase.get(app).dao()
        runBlocking {
            dao.insertAccount(AccountEntity(id = 21, name = "حساب قديم", type = "CASH", openingPiasters = 600000))
            val bank = AccountEntity(id = 22, name = "البنك", type = "BANK", openingPiasters = 0)
            dao.insertAccount(bank)
            val txId = dao.insertTransaction(TransactionEntity(type = "TRANSFER", amountPiasters = 100000, accountId = 21, toAccountId = 22))
            dao.deleteAccount(21)
            val saved = dao.transactionById(txId)
            assertNotNull(saved)
            assertEquals(100000L, accountBalance(bank, listOf(saved!!)))
        }
    }
    @Test fun overspendDialogCanCorrectOrContinue() {
        val dao = ZadDatabase.get(app).dao()
        runBlocking { dao.insertAccount(AccountEntity(id = 31, name = "محفظة اختبار", type = "CASH", openingPiasters = 10000)) }
        val vm = MainViewModel(app)
        compose.setContent { ZadAppTheme("gold", 1) { androidx.compose.material3.Surface { AddTransactionScreen(vm, "EXPENSE") } } }
        compose.waitUntil(10000) { compose.onAllNodesWithText("محفظة اختبار (نقدي)").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("المبلغ").performTextInput("150")
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        compose.onNodeWithText("محفظة اختبار (نقدي)").performScrollTo().performClick()
        compose.onNodeWithText("حفظ").performScrollTo().performClick()
        compose.onNodeWithText("المبلغ أكبر من اللي معاك").assertExists()
        val roots = compose.onAllNodes(isRoot())
        roots[roots.fetchSemanticsNodes().lastIndex].captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, evidence("overspend-dialog.png").outputStream())
        compose.onNodeWithText("عدّل المبلغ").performClick()
        compose.onNodeWithText("المبلغ أكبر من اللي معاك").assertDoesNotExist()
        compose.onNodeWithText("حفظ").performScrollTo().performClick()
        compose.onNodeWithText("كمل بالسالب").performClick()
        compose.waitUntil(10000) { vm.transactions.value.any { it.accountId == 31L } }
        val account = vm.accounts.value.first { it.id == 31L }
        assertEquals(-5000L, accountBalance(account, vm.transactions.value))
    }

}
