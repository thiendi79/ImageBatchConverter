package com.example.imagebatchconverter.ui

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@Composable
fun PickerScreen(
    // INPUT
    inputLabel: String,
    onReloadInput: () -> Unit,
    onPickInputFolder: () -> Unit,
    onClearPreview: () -> Unit,

    // preview data
    allUris: List<Uri>,
    selectedUris: Set<Uri>,
    onToggleSelect: (Uri) -> Unit,
    onRemoveOne: (Uri) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,

    // size+format
    sizeLabel: String,
    onPickSize: () -> Unit,
    formatLabel: String,
    onToggleFormat: () -> Unit,

    // OUTPUT
    outputLabel: String,
    onPickOutputFolder: () -> Unit,

    // convert
    onConvert: () -> Unit,
    isConverting: Boolean,
    progressCur: Int,
    progressTotal: Int,
    statusText: String,

    // auto delete
    autoDeleteInputOnSuccess: Boolean,
    onToggleAutoDelete: (Boolean) -> Unit,
    deleteCountdown: Int,
    deleteJobRunning: Boolean
) {
    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {

        // ===== INPUT ROW: reload (no passport) + change folder (passport) =====
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onReloadInput,
                modifier = Modifier.weight(1f)
            ) { Text(inputLabel) }

            OutlinedButton(onClick = onPickInputFolder) { Text("Đổi") }

            OutlinedButton(onClick = onClearPreview) { Text("Xoá preview") }
        }

        Spacer(Modifier.height(8.dp))

        // ===== SELECT ALL / DESELECT ALL =====
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onSelectAll,
                enabled = allUris.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) { Text("Chọn hết") }

            OutlinedButton(
                onClick = onDeselectAll,
                enabled = allUris.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) { Text("Bỏ chọn hết") }
        }

        Spacer(Modifier.height(8.dp))
        Text("Đã chọn: ${selectedUris.size} / ${allUris.size}")

        Spacer(Modifier.height(8.dp))

        // ===== SWITCH AUTO DELETE =====
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Tự xoá thư mục nhập (30s)")
            Switch(
                checked = autoDeleteInputOnSuccess,
                onCheckedChange = onToggleAutoDelete
            )
        }

        if (deleteJobRunning) {
            Spacer(Modifier.height(6.dp))
            Text("Đang đếm ngược: ${deleteCountdown}s")
        }

        Spacer(Modifier.height(10.dp))

        // ===== SIZE + FORMAT =====
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onPickSize,
                modifier = Modifier.weight(1f)
            ) { Text("Size: $sizeLabel") }

            OutlinedButton(
                onClick = onToggleFormat,
                modifier = Modifier.weight(1f)
            ) { Text("Format: $formatLabel") }
        }

        Spacer(Modifier.height(10.dp))

        // ===== OUTPUT =====
        OutlinedButton(
            onClick = onPickOutputFolder,
            modifier = Modifier.fillMaxWidth()
        ) { Text(outputLabel) }

        Spacer(Modifier.height(10.dp))

        // ===== CONVERT BUTTON =====
        Button(
            onClick = onConvert,
            enabled = !isConverting && selectedUris.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Chuyển đổi (Convert)") }

        Spacer(Modifier.height(8.dp))

        // ===== PROGRESS =====
        if (isConverting) {
            val p = if (progressTotal <= 0) 0f else (progressCur.toFloat() / progressTotal.toFloat())
            LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Text("Tiến trình: $progressCur / $progressTotal")
        }

        if (statusText.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(statusText)
        }

        Spacer(Modifier.height(10.dp))

        // ===== PREVIEW GRID =====
        if (allUris.isEmpty()) {
            Text("Preview trống. Hãy bấm “Nhập: … (Tải lại)” hoặc “Đổi” để chọn thư mục.")
            return
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(allUris, key = { it.toString() }) { uri ->
                val selected = selectedUris.contains(uri)

                Card(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clickable { onToggleSelect(uri) },
                    shape = RoundedCornerShape(12.dp),
                    border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
                ) {
                    Box(Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = uri,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Remove one from preview (only in app)
                        AssistChip(
                            onClick = { onRemoveOne(uri) },
                            label = { Text("X") },
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                        )

                        if (selected) {
                            AssistChip(
                                onClick = { /* no-op */ },
                                label = { Text("✓") },
                                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}