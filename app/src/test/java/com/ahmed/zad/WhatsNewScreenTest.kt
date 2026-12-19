package com.ahmed.zad

import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-ldrtl-w393dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WhatsNewScreenTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()

    @After fun stopViewModels() { TestVms.cancelAll() }

    @Before fun clear() {
        ZadDatabase.closeInstance(); app.deleteDatabase("zad.db")
        app.getSharedPreferences("zad_prefs", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun countsComeFromTheShippedList() {
        val (added, fixed, releases) = releaseCounts()
        assertEquals(zadReleases.sumOf { release -> release.items.count { it.kind == ReleaseKind.ADDED } }, added)
        assertEquals(zadReleases.sumOf { release -> release.items.count { it.kind == ReleaseKind.FIXED } }, fixed)
        assertEquals(zadReleases.size, releases)
        assertTrue("every item needs a one-line explanation", zadReleases.all { r -> r.items.all { it.line.isNotBlank() } })
        assertTrue("no emoji in the release copy", zadReleases.none { r ->
            r.items.any { it.title.any { ch -> ch.code in 0x1F300..0x1FAFF } || it.line.any { ch -> ch.code in 0x1F300..0x1FAFF } }
        })
        assertFalse("the personal line ships without the emoji", ZAD_PERSONAL_LINE.any { it.code in 0x1F300..0x1FAFF })
    }

    @Test fun screenShowsTabsCardsTimelineAndThePersonalLine() {
        val vm = TestVms.create(app)
        lateinit var host: android.view.View
        compose.setContent {
            host = LocalView.current
            ZadAppTheme("gold", 0) { Surface { WhatsNewScreen(vm) } }
        }
        compose.waitForIdle()
        compose.onNodeWithText("الجديد في زاد").assertExists()
        compose.onNodeWithText("اللي اتضاف").assertExists()
        compose.onNodeWithText("اللي اتصلح").assertExists()
        compose.onNodeWithText("اللي جاي").assertExists()
        compose.onNodeWithText("خمسين سر").assertExists()
        compose.onAllNodesWithText("جرّبه").onFirst().assertExists()
        capture(host, "whats-new-added")
        compose.onNodeWithText("اللي اتصلح").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("صفر إيموجي").assertExists()
        capture(host, "whats-new-fixed")
        compose.onNodeWithText("اللي جاي").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("تصدير أوسع").assertExists()
    }

    private fun capture(host: android.view.View, name: String) = compose.runOnIdle {
        val file = File("build/test-evidence/whatsnew/$name.png")
        file.parentFile?.mkdirs()
        screenshotOfView(host, file)
    }
}
