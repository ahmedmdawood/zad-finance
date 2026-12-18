package com.ahmed.zad

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DialogProbeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aPlainDialogWithATextFieldSettles() {
        val text = mutableStateOf("١٨/١٢/٢٠٢٦")
        compose.setContent {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("فترة المصاريف") },
                text = { OutlinedTextField(value = text.value, onValueChange = { text.value = it }, label = { Text("من") }, singleLine = true) },
                confirmButton = { TextButton(onClick = {}) { Text("حفظ") } },
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("فترة المصاريف").assertExists()
    }
}
