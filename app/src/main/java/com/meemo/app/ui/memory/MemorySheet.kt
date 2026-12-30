package com.meemo.app.ui.memory

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meemo.app.data.MemoryCategory
import com.meemo.app.data.MemoryEntry
import com.meemo.app.ui.hud.HudActionButton
import com.meemo.app.ui.theme.MeemoColors

/**
 * Phase 4 Local Memory Manager (PRD FR-12 & §11 Memory screen).
 * Lets the user review, add, edit, delete, or wipe all locally saved memories.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MemorySheet(
    memories: List<MemoryEntry>,
    onDismiss: () -> Unit,
    onAddMemory: (String, MemoryCategory) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onClearAll: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newMemoryText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(MemoryCategory.FACT) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MeemoColors.BgSurfaceSolid,
        contentColor = MeemoColors.IceWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "MEEMO MEMORY • PHASE 4",
                        style = MaterialTheme.typography.titleMedium,
                        color = MeemoColors.CyanCore
                    )
                    Text(
                        text = "Saved locally on this phone. Tip: say \"yaad rakhna ...\" or \"remember ...\"",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeemoColors.TextSecondary
                    )
                }
                if (memories.isNotEmpty()) {
                    HudActionButton(
                        label = "Wipe",
                        accentColor = MeemoColors.DangerCoral,
                        onClick = onClearAll
                    )
                }
            }

            // Add new memory row
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MemoryCategory.entries.forEach { cat ->
                    val selected = cat == selectedCategory
                    Text(
                        text = cat.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MeemoColors.BgVoid else MeemoColors.IceWhite,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (selected) MeemoColors.AmberAccent else MeemoColors.BgDeepNavy)
                            .border(
                                1.dp,
                                if (selected) MeemoColors.AmberAccent else MeemoColors.MutedSlate,
                                RoundedCornerShape(6.dp)
                            )
                            .clickable { selectedCategory = cat }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newMemoryText,
                    onValueChange = { newMemoryText = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Add a memory (e.g. Mujhe chai pasand hai)") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MeemoColors.CyanCore,
                        unfocusedBorderColor = MeemoColors.MutedSlate,
                        focusedTextColor = MeemoColors.IceWhite,
                        unfocusedTextColor = MeemoColors.IceWhite,
                        cursorColor = MeemoColors.CyanCore
                    )
                )
                HudActionButton(
                    label = "Save",
                    accentColor = MeemoColors.CyanCore,
                    isActive = newMemoryText.isNotBlank(),
                    onClick = {
                        val trimmed = newMemoryText.trim()
                        if (trimmed.isNotEmpty()) {
                            onAddMemory(trimmed, selectedCategory)
                            newMemoryText = ""
                        }
                    }
                )
            }

            HorizontalDivider(color = MeemoColors.CyanCore.copy(alpha = 0.25f))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (memories.isEmpty()) {
                    item {
                        Text(
                            text = "No saved memories yet. Anything you save here stays across app restarts and helps MEEMO remember your preferences.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MeemoColors.TextSecondary,
                            modifier = Modifier.padding(vertical = 18.dp)
                        )
                    }
                }
                items(memories, key = { it.id }) { mem ->
                    val shape = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(MeemoColors.BgDeepNavy)
                            .border(1.dp, MeemoColors.CyanCore.copy(alpha = 0.35f), shape)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = mem.category.label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 8.sp,
                                color = MeemoColors.AmberSoft
                            )
                            Text(
                                text = mem.content,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MeemoColors.IceWhite
                            )
                        }
                        Text(
                            text = "DEL",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            color = MeemoColors.DangerCoral,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { onDeleteMemory(mem.id) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
