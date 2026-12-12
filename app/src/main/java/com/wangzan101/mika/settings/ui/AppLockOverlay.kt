package com.wangzan101.mika.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.studio.DeepshStudioPrefs
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/** Fullscreen PIN lock gate shown on cold launch whenever the user configured a security PIN. */
@Composable
fun AppLockGate(onUnlocked: () -> Unit) {
    BackHandler(enabled = true) {}
    val context = LocalContext.current
    val c = MikaTheme.colors
    var entered by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }

    fun pushDigit(d: Char) {
        if (entered.length >= 8) return
        wrong = false
        val next = entered + d
        entered = next
        if (next.length >= 4 && DeepshStudioPrefs.verifyPin(context, next)) {
            onUnlocked()
        }
    }

    fun trySubmit() {
        if (DeepshStudioPrefs.verifyPin(context, entered)) {
            onUnlocked()
        } else {
            wrong = true
            entered = ""
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xFF09080E)).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Image(
                painterResource(R.drawable.mika_launcher_art),
                contentDescription = null,
                modifier = Modifier.size(68.dp).clip(RoundedCornerShape(18.dp)),
            )
            Text("Deepsh AI Studio", style = MikaType.Title, fontWeight = FontWeight.Bold, color = Color.White)
            Text(
                if (wrong) "Incorrect PIN — try again" else "Enter your security PIN",
                style = MikaType.Body,
                color = if (wrong) c.bad else Color(0xFFA8A3B3),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val dotSlots = maxOf(4, entered.length)
                for (i in 0 until dotSlots) {
                    val filled = i < entered.length
                    Box(
                        Modifier.size(13.dp).clip(CircleShape)
                            .background(if (filled) Color(0xFFE11D48) else Color(0xFF282233)),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            val rows = listOf(listOf('1', '2', '3'), listOf('4', '5', '6'), listOf('7', '8', '9'))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        row.forEach { ch ->
                            PinKeyButton(ch.toString()) { pushDigit(ch) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    PinKeyButton("DEL", small = true) {
                        wrong = false
                        if (entered.isNotEmpty()) entered = entered.dropLast(1)
                    }
                    PinKeyButton("0") { pushDigit('0') }
                    PinKeyButton("OK", small = true) { trySubmit() }
                }
            }
        }
    }
}

@Composable
private fun PinKeyButton(label: String, small: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(70.dp).clip(CircleShape)
            .background(Color(0xFF17131F))
            .border(1.dp, Color(0xFF2E2538), CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = if (small) 14.sp else 22.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Dialog to create, update, or remove the Deepsh Studio launch PIN. */
@Composable
fun PinSetupDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val hasExisting = remember { DeepshStudioPrefs.hasPin(context) }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasExisting) "Update or Remove PIN" else "Set App Lock PIN") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Enter 4 to 8 digits to lock Deepsh AI Studio when opening.", style = MikaType.Caption)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value ->
                        if (value.all { it.isDigit() } && value.length <= 8) {
                            pin = value
                            error = null
                        }
                    },
                    label = { Text("PIN (4-8 digits)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { msg -> Text(msg, style = MikaType.Hint, color = MikaTheme.colors.bad) }
            }
        },
        actions = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasExisting) {
                    MikaButton(
                        text = "Turn Off",
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                        onClick = {
                            DeepshStudioPrefs.setPin(context, null)
                            onDismiss()
                        },
                    )
                }
                Spacer(Modifier.weight(1f))
                MikaButton(text = "Cancel", kind = ButtonKind.Tonal, size = ButtonSize.Small, onClick = onDismiss)
                MikaButton(
                    text = "Save PIN",
                    size = ButtonSize.Small,
                    onClick = {
                        if (pin.length < 4) {
                            error = "Enter at least 4 digits"
                        } else {
                            DeepshStudioPrefs.setPin(context, pin)
                            onDismiss()
                        }
                    },
                )
            }
        },
    )
}
