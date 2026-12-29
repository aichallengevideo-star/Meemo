package com.meemo.app.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.meemo.app.ui.hud.HudActionButton
import com.meemo.app.ui.theme.MeemoColors

/**
 * First-run name setup panel matching PRD §4.1:
 * Greets "Good morning" and asks "What should I call you?"
 * Validates non-empty input and saves locally only after submission.
 */
@Composable
fun OnboardingNamePanel(
    validationError: String?,
    onClearError: () -> Unit,
    onSubmitName: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var nameInput by remember { mutableStateOf("") }
    val shape = CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MeemoColors.BgSurface)
            .border(1.2.dp, MeemoColors.CyanCore.copy(alpha = 0.65f), shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "INITIALIZATION • FIRST LAUNCH",
            style = MaterialTheme.typography.labelSmall,
            color = MeemoColors.AmberSoft
        )
        Text(
            text = "Good morning. What should I call you?",
            style = MaterialTheme.typography.titleMedium,
            color = MeemoColors.IceWhite
        )
        Text(
            text = "Your preferred name is saved locally on this device only. You can change or clear it anytime in Setup.",
            style = MaterialTheme.typography.bodyMedium,
            color = MeemoColors.TextSecondary
        )

        OutlinedTextField(
            value = nameInput,
            onValueChange = {
                nameInput = it
                if (validationError != null) onClearError()
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Preferred name") },
            placeholder = { Text("Enter your name") },
            isError = validationError != null,
            supportingText = if (validationError != null) {
                { Text(validationError, color = MeemoColors.DangerCoral) }
            } else null,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = { onSubmitName(nameInput) }
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MeemoColors.CyanCore,
                unfocusedBorderColor = MeemoColors.MutedSlate,
                focusedTextColor = MeemoColors.IceWhite,
                unfocusedTextColor = MeemoColors.IceWhite,
                cursorColor = MeemoColors.CyanCore,
                focusedLabelColor = MeemoColors.CyanCore,
                unfocusedLabelColor = MeemoColors.TextSecondary,
                errorBorderColor = MeemoColors.DangerCoral
            )
        )

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            HudActionButton(
                label = "Save & Begin",
                accentColor = MeemoColors.CyanCore,
                isActive = true,
                onClick = { onSubmitName(nameInput) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
