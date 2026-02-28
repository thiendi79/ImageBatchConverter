package com.example.imagebatchconverter

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.imagebatchconverter.ui.PickerScreen
import com.example.imagebatchconverter.ui.theme.ImageBatchConverterTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.dataStore by preferencesDataStore(name = "ibc_prefs")

private val KEY_INPUT_URI = stringPreferencesKey("input_uri")
private val KEY_OUTPUT_URI = stringPreferencesKey("output_uri")
private val KEY_SIZE_INDEX = intPreferencesKey("size_index")
private val KEY_FORMAT_PNG = booleanPreferencesKey("format_png")
private val KEY_AUTO_DELETE = booleanPreferencesKey("auto_delete")

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            ImageBatchConverterTheme {
                val ctx = LocalContext.current
                val scope = rememberCoroutineScope()

                // ====== STATE ======
                var inputTreeUri by remember { mutableStateOf<Uri?>(null) }
                var outputTreeUri by remember { mutableStateOf<Uri?>(null) }

                var allUris by remember { mutableStateOf<List<Uri>>(emptyList()) }          // preview list
                var selectedUris by remember { mutableStateOf<Set<Uri>>(emptySet()) }       // selected for convert

                // size list: include portrait + landscape
                val sizes = remember {
                    listOf(
                        480 to 640,   // ✅ default (portrait)
                        320 to 240,
                        640 to 480,
                        960 to 720,
                        1440 to 1080,
                        720 to 960,
                        1080 to 1440
                    )
                }

                var sizeIndex by remember { mutableIntStateOf(0) }     // ✅ default = 480x640
                var formatPng by remember { mutableStateOf(false) }     // default JPG
                var autoDelete by remember { mutableStateOf(true) }     // ✅ default ON

                var isConverting by remember { mutableStateOf(false) }
                var progressCur by remember { mutableIntStateOf(0) }
                var progressTotal by remember { mutableIntStateOf(0) }
                var statusText by remember { mutableStateOf("") }

                var deleteCountdown by remember { mutableIntStateOf(0) }
                var deleteJobRunning by remember { mutableStateOf(false) }

                // ====== LOAD PREFS ONCE ======
                LaunchedEffect(Unit) {
                    val prefs = ctx.dataStore.data.first()
                    inputTreeUri = prefs[KEY_INPUT_URI]?.let { Uri.parse(it) }
                    outputTreeUri = prefs[KEY_OUTPUT_URI]?.let { Uri.parse(it) }
                    sizeIndex = prefs[KEY_SIZE_INDEX] ?: 0
                    formatPng = prefs[KEY_FORMAT_PNG] ?: false
                    autoDelete = prefs[KEY_AUTO_DELETE] ?: true

                    // auto load preview from remembered folder (NO picker)
                    inputTreeUri?.let { uri ->
                        if (hasPersistedPermission(ctx, uri, wantWrite = true)) {
                            val list = listImagesFromTree(ctx, uri)
                            allUris = list
                            selectedUris = list.toSet()
                            statusText = if (list.isEmpty()) "Thư mục nhập rỗng." else "Đã tải ${list.size} ảnh."
                        } else {
                            statusText = "Mất quyền thư mục nhập. Bấm Đổi để cấp lại."
                        }
                    }
                }

                // ====== PICKERS ======
                val pickInputFolder = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree()
                ) { uri ->
                    if (uri != null) {
                        persistTreePermission(ctx, uri, readWrite = true)
                        inputTreeUri = uri
                        scope.launch {
                            ctx.dataStore.edit { it[KEY_INPUT_URI] = uri.toString() }
                        }
                        scope.launch {
                            val list = listImagesFromTree(ctx, uri)
                            allUris = list
                            selectedUris = list.toSet()
                            statusText = if (list.isEmpty()) "Thư mục nhập rỗng." else "Đã tải ${list.size} ảnh."
                        }
                    }
                }

                val pickOutputFolder = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree()
                ) { uri ->
                    if (uri != null) {
                        persistTreePermission(ctx, uri, readWrite = true)
                        outputTreeUri = uri
                        scope.launch {
                            ctx.dataStore.edit { it[KEY_OUTPUT_URI] = uri.toString() }
                        }
                        statusText = "Đã chọn thư mục xuất."
                    }
                }

                fun inputLabel(): String {
                    return if (inputTreeUri == null) "Nhập: Chưa chọn thư mục"
                    else "Nhập: Đã chọn (Tải lại)"
                }

                fun outputLabel(): String {
                    return if (outputTreeUri == null) "Xuất: Chưa chọn thư mục"
                    else "Xuất: Đã chọn"
                }

                fun reloadPreview() {
                    val uri = inputTreeUri
                    if (uri == null) {
                        statusText = "Chưa chọn thư mục nhập."
                        return
                    }
                    if (!hasPersistedPermission(ctx, uri, wantWrite = true)) {
                        statusText = "Mất quyền thư mục nhập. Bấm Đổi để cấp lại."
                        return
                    }
                    scope.launch {
                        val list = listImagesFromTree(ctx, uri)
                        allUris = list
                        selectedUris = list.toSet()
                        statusText = if (list.isEmpty()) "Thư mục nhập rỗng." else "Đã tải ${list.size} ảnh."
                    }
                }

                fun clearPreviewOnlyInApp() {
                    allUris = emptyList()
                    selectedUris = emptySet()
                    statusText = "Đã xoá hết preview (chỉ trong app)."
                }

                fun toggleSelect(uri: Uri) {
                    selectedUris = if (selectedUris.contains(uri)) selectedUris - uri else selectedUris + uri
                }

                fun removeOneFromPreview(uri: Uri) {
                    allUris = allUris.filter { it != uri }
                    selectedUris = selectedUris - uri
                }

                fun selectAll() {
                    selectedUris = allUris.toSet()
                }

                fun deselectAll() {
                    selectedUris = emptySet()
                }

                fun currentSizeLabel(): String {
                    val (w, h) = sizes[sizeIndex.coerceIn(0, sizes.lastIndex)]
                    return "${w}x${h}"
                }

                fun currentFormatLabel(): String = if (formatPng) "PNG" else "JPG"

                fun savePrefsSizeFormatAuto() {
                    scope.launch {
                        ctx.dataStore.edit {
                            it[KEY_SIZE_INDEX] = sizeIndex
                            it[KEY_FORMAT_PNG] = formatPng
                            it[KEY_AUTO_DELETE] = autoDelete
                        }
                    }
                }

                // ====== CONVERT ======
                fun startConvert() {
                    val outUri = outputTreeUri
                    val inUri = inputTreeUri

                    if (inUri == null) {
                        statusText = "Chưa chọn thư mục nhập."
                        return
                    }
                    if (outUri == null) {
                        statusText = "Chưa chọn thư mục xuất."
                        return
                    }
                    if (selectedUris.isEmpty()) {
                        statusText = "Chưa chọn ảnh nào."
                        return
                    }

                    if (!hasPersistedPermission(ctx, inUri, wantWrite = true)) {
                        statusText = "Mất quyền thư mục nhập. Bấm Đổi để cấp lại."
                        return
                    }
                    if (!hasPersistedPermission(ctx, outUri, wantWrite = true)) {
                        statusText = "Mất quyền thư mục xuất. Bấm chọn lại."
                        return
                    }

                    savePrefsSizeFormatAuto()

                    scope.launch {
                        isConverting = true
                        statusText = "Đang chuyển đổi..."
                        progressCur = 0
                        progressTotal = selectedUris.size

                        val (targetW, targetH) = sizes[sizeIndex.coerceIn(0, sizes.lastIndex)]
                        val outFolder = DocumentFile.fromTreeUri(ctx, outUri)

                        if (outFolder == null) {
                            statusText = "Không mở được thư mục xuất."
                            isConverting = false
                            return@launch
                        }

                        val ok = withContext(Dispatchers.IO) {
                            convertBatch(
                                ctx = ctx,
                                inputUris = selectedUris.toList(),
                                outFolder = outFolder,
                                targetW = targetW,
                                targetH = targetH,
                                png = formatPng
                            ) { done, total ->
                                // update progress from IO thread -> post to main
                                // (safe via scope on main)
                                scope.launch {
                                    progressCur = done
                                    progressTotal = total
                                }
                            }
                        }

                        isConverting = false

                        if (!ok) {
                            statusText = "Có lỗi trong quá trình convert."
                            return@launch
                        }

                        statusText = "Convert thành công (${progressCur}/${progressTotal})."

                        // ===== AUTO DELETE INPUT FOLDER CONTENT AFTER 30s =====
                        if (autoDelete) {
                            deleteJobRunning = true
                            deleteCountdown = 30
                            while (deleteCountdown > 0) {
                                if (!autoDelete) {
                                    statusText = "Đã huỷ tự xoá (bạn gạt tắt)."
                                    deleteJobRunning = false
                                    deleteCountdown = 0
                                    return@launch
                                }
                                statusText = "Thành công. Sẽ xoá thư mục nhập sau ${deleteCountdown}s..."
                                delay(1000)
                                deleteCountdown -= 1
                            }

                            if (autoDelete) {
                                val deleted = withContext(Dispatchers.IO) {
                                    deleteAllChildrenInTree(ctx, inUri)
                                }
                                statusText = if (deleted)
                                    "Đã xoá sạch thư mục nhập (30s sau thành công)."
                                else
                                    "Không xoá được thư mục nhập (thiếu quyền/ROM chặn)."

                                // refresh preview (and keep it empty if folder was deleted)
                                reloadPreview()
                            }
                            deleteJobRunning = false
                        }
                    }
                }

                PickerScreen(
                    // INPUT
                    inputLabel = inputLabel(),
                    onReloadInput = { reloadPreview() },     // ✅ NO picker
                    onPickInputFolder = { pickInputFolder.launch(null) }, // only when user wants to change
                    onClearPreview = { clearPreviewOnlyInApp() },

                    // Preview data
                    allUris = allUris,
                    selectedUris = selectedUris,
                    onToggleSelect = { toggleSelect(it) },
                    onRemoveOne = { removeOneFromPreview(it) },
                    onSelectAll = { selectAll() },
                    onDeselectAll = { deselectAll() },

                    // Size + Format
                    sizeLabel = currentSizeLabel(),
                    onPickSize = {
                        sizeIndex = (sizeIndex + 1) % sizes.size
                        savePrefsSizeFormatAuto()
                    },
                    formatLabel = currentFormatLabel(),
                    onToggleFormat = {
                        formatPng = !formatPng
                        savePrefsSizeFormatAuto()
                    },

                    // OUTPUT
                    outputLabel = outputLabel(),
                    onPickOutputFolder = { pickOutputFolder.launch(null) },

                    // Convert
                    onConvert = { startConvert() },
                    isConverting = isConverting,
                    progressCur = progressCur,
                    progressTotal = progressTotal,
                    statusText = statusText,

                    // Auto delete switch
                    autoDeleteInputOnSuccess = autoDelete,
                    onToggleAutoDelete = {
                        autoDelete = it
                        savePrefsSizeFormatAuto()
                    },
                    deleteCountdown = deleteCountdown,
                    deleteJobRunning = deleteJobRunning
                )
            }
        }
    }
}

// ===================== HELPERS =====================

private fun persistTreePermission(ctx: Context, uri: Uri, readWrite: Boolean) {
    val flags = if (readWrite) {
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    } else {
        Intent.FLAG_GRANT_READ_URI_PERMISSION
    }
    try {
        ctx.contentResolver.takePersistableUriPermission(uri, flags)
    } catch (_: SecurityException) {
        // ignore
    }
}

private fun hasPersistedPermission(ctx: Context, uri: Uri, wantWrite: Boolean): Boolean {
    val list = ctx.contentResolver.persistedUriPermissions
    return list.any {
        it.uri == uri &&
                it.isReadPermission &&
                (!wantWrite || it.isWritePermission)
    }
}

private suspend fun listImagesFromTree(ctx: Context, treeUri: Uri): List<Uri> = withContext(Dispatchers.IO) {
    val folder = DocumentFile.fromTreeUri(ctx, treeUri) ?: return@withContext emptyList()
    folder.listFiles()
        .filter { it.isFile }
        .filter {
            val t = it.type ?: ""
            t.startsWith("image/")
        }
        .map { it.uri }
}

private fun timestampForName(): String {
    val sdf = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US)
    return sdf.format(Date())
}

private suspend fun convertBatch(
    ctx: Context,
    inputUris: List<Uri>,
    outFolder: DocumentFile,
    targetW: Int,
    targetH: Int,
    png: Boolean,
    onProgress: (done: Int, total: Int) -> Unit
): Boolean = withContext(Dispatchers.IO) {

    val total = inputUris.size
    val ext = if (png) "png" else "jpg"
    val mime = if (png) "image/png" else "image/jpeg"
    val quality = if (png) 100 else 92

    val baseTs = timestampForName() // one base for the batch

    inputUris.forEachIndexed { idx, uri ->
        try {
            onProgress(idx, total)

            val original = ctx.contentResolver.openInputStream(uri)?.use { ins ->
                BitmapFactory.decodeStream(ins)
            } ?: return@withContext false

            // Fit width
            val newW = targetW
            val newH = (original.height * (newW.toDouble() / original.width.toDouble())).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(original, newW, newH, true)

            // Create output bitmap targetW x targetH
            val outBmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(outBmp)
            canvas.drawColor(Color.WHITE)

            if (newH >= targetH) {
                // Crop center vertically
                val y = (newH - targetH) / 2
                val cropped = Bitmap.createBitmap(scaled, 0, y, targetW, targetH)
                canvas.drawBitmap(cropped, 0f, 0f, null)
                cropped.recycle()
            } else {
                // Center with white top/bottom
                val top = (targetH - newH) / 2f
                canvas.drawBitmap(scaled, 0f, top, null)
            }

            // Unique name: CV-TS-001.ext
            val fileName = "CV-$baseTs-${String.format(Locale.US, "%03d", idx + 1)}.$ext"
            val outFile = outFolder.createFile(mime, fileName) ?: run {
                original.recycle()
                scaled.recycle()
                outBmp.recycle()
                return@withContext false
            }

            ctx.contentResolver.openOutputStream(outFile.uri)?.use { os ->
                val fmt = if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                outBmp.compress(fmt, quality, os)
            } ?: run {
                original.recycle()
                scaled.recycle()
                outBmp.recycle()
                return@withContext false
            }

            original.recycle()
            scaled.recycle()
            outBmp.recycle()
        } catch (_: Exception) {
            return@withContext false
        }
    }

    onProgress(total, total)
    true
}

private fun deleteAllChildrenInTree(ctx: Context, treeUri: Uri): Boolean {
    return try {
        val folder = DocumentFile.fromTreeUri(ctx, treeUri) ?: return false
        var ok = true
        for (child in folder.listFiles()) {
            ok = ok && child.delete()
        }
        ok
    } catch (_: Exception) {
        false
    }
}