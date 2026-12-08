package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.CustomGroupEntity
import com.example.data.db.MediaItemEntity
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.tvFocusSurface

data class ChannelActionItem(
    val icon: ImageVector,
    val label: String,
    val active: Boolean = false,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

@Composable
fun ChannelActionSheetDialog(
    item: MediaItemEntity,
    isFavorite: Boolean,
    memberGroupCount: Int,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onOpenEpg: () -> Unit,
    onOpenCatchup: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenGroups: () -> Unit,
    onRename: (String) -> Unit,
    onPinShortcut: () -> Unit,
    onLaunchExternal: () -> Unit,
    onHideItem: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    var showRenameDialog by remember { mutableStateOf(false) }

    BackHandler { onDismiss() }

    val actions = remember(item, isFavorite, memberGroupCount) {
        buildList {
            add(ChannelActionItem(Icons.Default.PlayArrow, "Oynat", onClick = onPlay))
            if (item.kind == "live") {
                add(ChannelActionItem(Icons.Default.Schedule, "EPG / Yayın Akışı", onClick = onOpenEpg))
                add(ChannelActionItem(Icons.Default.History, "Geriye Dönük İzle (Catch-up)", onClick = onOpenCatchup))
            }
            add(
                ChannelActionItem(
                    icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    label = if (isFavorite) "Favorilerden Çıkar" else "Favorilere Ekle",
                    active = isFavorite,
                    onClick = onToggleFavorite
                )
            )
            add(
                ChannelActionItem(
                    icon = Icons.Default.FolderSpecial,
                    label = if (memberGroupCount > 0) "Gruplarım ($memberGroupCount grupta)" else "Gruplarıma Ekle",
                    active = memberGroupCount > 0,
                    onClick = onOpenGroups
                )
            )
            add(
                ChannelActionItem(
                    icon = Icons.Default.Edit,
                    label = "Yeniden Adlandır",
                    onClick = { showRenameDialog = true }
                )
            )
            add(ChannelActionItem(Icons.Default.PushPin, "Ana Ekrana Kısayol Sabitle", onClick = onPinShortcut))
            add(ChannelActionItem(androidx.compose.material.icons.Icons.AutoMirrored.Filled.OpenInNew, "Harici Oynatıcıda Aç", onClick = onLaunchExternal))
            add(
                ChannelActionItem(
                    icon = Icons.Default.VisibilityOff,
                    label = "Listeden Gizle",
                    destructive = true,
                    onClick = onHideItem
                )
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(onClick = onDismiss)
            .testTag("channel_action_sheet"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .clickable(enabled = false) {}
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(palette.border)
                        .align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.categoryName} • ${item.kind.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    maxLines = 1
                )
                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    actions.forEachIndexed { idx, act ->
                        val tint = when {
                            act.destructive -> palette.danger
                            act.active -> palette.primary
                            else -> palette.textPrimary
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusSurface(
                                    baseBackground = Color.Transparent,
                                    onClick = {
                                        if (act.label == "Yeniden Adlandır") {
                                            act.onClick()
                                        } else {
                                            act.onClick()
                                            onDismiss()
                                        }
                                    }
                                )
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                .testTag("channel_action_$idx"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(act.icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                            Text(
                                text = act.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = tint,
                                modifier = Modifier.weight(1f)
                            )
                            if (act.active) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Surface(
                    color = palette.surfaceElevated,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusSurface(baseBackground = palette.surfaceElevated, onClick = onDismiss)
                        .testTag("channel_action_cancel")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("İptal", fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        var newName by remember { mutableStateOf(item.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Yeniden Adlandır") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Özel Kanal Adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val trimmed = newName.trim()
                    if (trimmed.isNotEmpty()) {
                        onRename(trimmed)
                    }
                    showRenameDialog = false
                    onDismiss()
                }) { Text("Kaydet") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("İptal") }
            }
        )
    }
}

@Composable
fun CustomGroupDialog(
    itemName: String,
    allGroups: List<CustomGroupEntity>,
    memberGroupIds: Set<String>,
    onToggleGroup: (groupName: String) -> Unit,
    onDeleteGroup: (groupId: String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    var newGroupName by remember { mutableStateOf("") }

    BackHandler { onDismiss() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(onClick = onDismiss)
            .testTag("custom_group_dialog"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .clickable(enabled = false) {}
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(palette.border)
                        .align(Alignment.CenterHorizontally)
                )
                Text(
                    text = "Gruplarım",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                Text(
                    text = itemName,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Column(
                    modifier = Modifier
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (allGroups.isEmpty()) {
                        Text(
                            text = "Henüz özel grup oluşturmadınız. Aşağıdan ilk grubunuzu ekleyin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        allGroups.forEach { group ->
                            val isMember = group.id in memberGroupIds
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .tvFocusSurface(
                                            selected = isMember,
                                            baseBackground = palette.surfaceElevated,
                                            onClick = { onToggleGroup(group.name) }
                                        )
                                        .padding(horizontal = 12.dp, vertical = 12.dp)
                                        .testTag("group_toggle_${group.name}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isMember) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                        contentDescription = null,
                                        tint = if (isMember) palette.primary else palette.textSecondary
                                    )
                                    Text(
                                        text = group.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isMember) palette.primary else palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteGroup(group.id) },
                                    modifier = Modifier.testTag("group_delete_${group.name}")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Grubu sil", tint = palette.danger)
                                }
                            }
                        }
                    }
                }

                // Create new group input
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newGroupName,
                        onValueChange = { newGroupName = it },
                        placeholder = { Text("Yeni grup adı…") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("group_new_input")
                    )
                    Button(
                        onClick = {
                            val trimmed = newGroupName.trim()
                            if (trimmed.isNotEmpty()) {
                                onToggleGroup(trimmed)
                                newGroupName = ""
                            }
                        },
                        enabled = newGroupName.trim().isNotEmpty(),
                        modifier = Modifier.testTag("group_create_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Oluştur")
                    }
                }

                Surface(
                    color = palette.surfaceElevated,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusSurface(baseBackground = palette.surfaceElevated, onClick = onDismiss)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Tamam", fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    }
                }
            }
        }
    }
}
