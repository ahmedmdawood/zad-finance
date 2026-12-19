package com.ahmed.zad

import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-ldrtl-w393dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SecretsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()

    @After fun stopViewModels() { TestVms.cancelAll() }

    @Before fun clear() {
        app.getSharedPreferences("zad_prefs", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun gatePhraseAcceptsBothDigitSetsAndSpacing() {
        assertTrue(isSecretGatePhrase("يارب احمد يجيب gpa 4"))
        assertTrue(isSecretGatePhrase("  يارب   احمد يجيب gpa 4  "))
        assertTrue(isSecretGatePhrase("يارب احمد يجيب GPA ٤"))
        assertFalse(isSecretGatePhrase("يارب احمد يجيب gpa"))
        assertFalse(isSecretGatePhrase(""))
    }

    @Test fun birthdaySecretAcceptsEveryShapeAndCountsYears() {
        listOf("15/2/2008", "15-2-2008", "١٥/٢/٢٠٠٨", "15.2.2008", " 15 / 2 / 2008 ").forEach {
            assertTrue(it, isBirthdaySecret(it))
        }
        assertFalse(isBirthdaySecret("16/2/2008"))
        assertFalse(isBirthdaySecret("15/2/2009"))
        assertFalse(isBirthdaySecret("مش تاريخ"))
        val birth = LocalDate.of(2008, 2, 15)
        assertEquals(19, ageOn(birth, LocalDate.of(2027, 2, 15)))
        assertEquals(18, ageOn(birth, LocalDate.of(2027, 2, 14)))
        assertEquals(18, ageOn(birth, LocalDate.of(2026, 12, 18)))
        assertEquals(0, ageOn(birth, birth))
    }

    @Test fun secretsStayLockedUntilTheGateAndTheHintBudgetIsTen() {
        val vm = TestVms.create(app)
        assertFalse(vm.secretsUnlocked.value)
        assertFalse("nothing answers before the gate", vm.markSecretFound(1))
        assertTrue(vm.foundSecrets.value.isEmpty())

        assertTrue(vm.checkSecretGate("يارب احمد يجيب GPA ٤"))
        assertTrue(vm.secretsUnlocked.value)
        assertTrue(vm.markSecretFound(1))
        assertFalse("the same secret does not count twice", vm.markSecretFound(1))
        assertEquals(setOf(1), vm.foundSecrets.value)

        repeat(SECRET_HINTS_TOTAL) { assertNotNull("hint ${it + 1}", vm.takeSecretHint()) }
        assertEquals(0, vm.hintsLeft.value)
        assertNull("the eleventh hint is refused", vm.takeSecretHint())
        assertEquals(SECRET_HINTS_TOTAL, ZadPrefs(app).secretHintsUsed)

        val reopened = TestVms.create(app)
        assertEquals(setOf(1), reopened.foundSecrets.value)
        assertEquals(0, reopened.hintsLeft.value)
        assertTrue(reopened.secretsUnlocked.value)
    }

    @Test fun foundSecretsRoundTripThroughPrefs() {
        assertEquals(setOf(3, 7, 50), decodeFoundSecrets(encodeFoundSecrets(setOf(50, 3, 7))))
        assertEquals(emptySet<Int>(), decodeFoundSecrets(""))
        assertEquals(emptySet<Int>(), decodeFoundSecrets("0, 51, x"))
        assertEquals(SECRET_TOTAL, zadSecrets.size)
        assertEquals((1..SECRET_TOTAL).toList(), zadSecrets.map { it.id })
        assertEquals(SECRET_TOTAL, zadSecrets.map { it.title }.toSet().size)
        assertTrue(zadSecrets.all { it.hint.isNotBlank() })
    }

    @Test fun secretFiftyLineReadsTheCounter() {
        assertTrue(secretFiftyCounterLine(1).contains("أول مرة"))
        assertTrue(secretFiftyCounterLine(30).contains("٣٠"))
        assertTrue(secretFiftyCounterLine(SECRET_TOTAL).contains("خلّصت"))
    }

    @Test fun secretsPageRenders() {
        val vm = TestVms.create(app)
        vm.checkSecretGate(SECRET_GATE_PHRASE)
        listOf(1, 3, 9, 41, 44, 50).forEach { vm.markSecretFound(it) }
        lateinit var host: android.view.View
        compose.setContent {
            host = LocalView.current
            ZadAppTheme("gold", 0) { Surface { SecretsScreen(vm) } }
        }
        compose.waitForIdle()
        compose.onNodeWithText("أسرار زاد").assertExists()
        compose.onNodeWithText("لقيت ٦ من ٥٠").assertExists()
        compose.onNodeWithText("تلميح").assertExists()
        capture(host, "secrets-page")
    }

    @Test fun activationOverlayPlaysItsThreeBeats() {
        lateinit var host: android.view.View
        compose.mainClock.autoAdvance = false
        compose.setContent {
            host = LocalView.current
            ZadAppTheme("gold", 0) { Surface { SecretActivationOverlay(onDone = {}) } }
        }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("منطقة ممنوع الدخول").assertExists()
        capture(host, "secrets-stage1-warning")
        compose.mainClock.advanceTimeBy(1500)
        compose.mainClock.advanceTimeBy(1200)
        compose.onNodeWithText("جاري", substring = true).assertExists()
        capture(host, "secrets-stage2-decrypt")
        compose.mainClock.advanceTimeBy(1600)
        compose.onNodeWithText("اتفعّل سيستم الأسرار").assertExists()
        compose.onNodeWithText("ادخل").assertExists()
        capture(host, "secrets-stage3-congrats")
    }

    private fun capture(host: android.view.View, name: String) = compose.runOnIdle {
        val file = File("build/test-evidence/secrets/$name.png")
        file.parentFile?.mkdirs()
        screenshotOfView(host, file)
    }
}
