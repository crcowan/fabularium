package com.luxlunae.fabularium.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.luxlunae.fabularium.play.GameIfdbExtras
import com.luxlunae.fabularium.play.IfdbResourceLink
import com.luxlunae.fabularium.play.LocalGameDoc
import com.luxlunae.fabularium.play.LocalGameDocsScanner
import com.luxlunae.fabularium.storage.FabulariumStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val INLINE_TEXT_EXTENSIONS = setOf("txt", "md", "sol", "1st", "nfo", "log", "rtf")
private val INLINE_IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp")

fun openLocalDocument(
    context: Context,
    file: File,
    onShowInAppViewer: (File) -> Unit
) {
    val ext = file.extension.lowercase(Locale.ROOT)
    if (ext in INLINE_TEXT_EXTENSIONS || ext in INLINE_IMAGE_EXTENSIONS || ext == "gmp") {
        onShowInAppViewer(file)
        return
    }
    if (!tryLaunchExternalViewer(context, file)) {
        onShowInAppViewer(file)
    }
}

fun tryLaunchExternalViewer(context: Context, file: File): Boolean {
    return try {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = when (file.extension.lowercase(Locale.ROOT)) {
            "pdf" -> "application/pdf"
            "html", "htm" -> "text/html"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            else -> "text/plain"
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameDocsAndResourcesSection(
    localDocs: List<LocalGameDoc>,
    extras: GameIfdbExtras,
    downloadingUrl: String?,
    onOpenLocalDoc: (File) -> Unit,
    onOpenRemoteUrl: (String) -> Unit,
    onDownloadResource: ((IfdbResourceLink) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val gameSpecificDocs = remember(localDocs) { localDocs.filter { it.isGameSpecific } }
    val collectionDocs = remember(localDocs) { localDocs.filterNot { it.isGameSpecific } }
    var showCollectionDocs by remember { mutableStateOf(false) }

    val hasAnyContent = localDocs.isNotEmpty() || !extras.isEmpty
    if (!hasAnyContent) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (extras.playTimeMinutes != null || extras.ifdbUrl.isNotBlank()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                extras.playTimeMinutes?.let { mins ->
                    val label = if (mins >= 60) {
                        val h = mins / 60
                        val m = mins % 60
                        if (m == 0) "~${h}h play time" else "~${h}h ${m}m"
                    } else {
                        "~${mins}m play time"
                    }
                    AssistChip(onClick = {}, label = { Text(label) })
                }
                if (extras.ifdbUrl.isNotBlank()) {
                    OutlinedButton(onClick = { onOpenRemoteUrl(extras.ifdbUrl) }) {
                        Text("View Page on IFDB")
                    }
                }
            }
        }

        val sortedResources = remember(extras.resources) {
            extras.resources.sortedWith(
                compareBy<IfdbResourceLink> { it.cachedLocalPath == null }
                    .thenBy { res ->
                        when (res.category) {
                            com.luxlunae.fabularium.play.GameDocCategory.MAP -> 0
                            com.luxlunae.fabularium.play.GameDocCategory.MANUAL -> 1
                            com.luxlunae.fabularium.play.GameDocCategory.HINTS -> 2
                            com.luxlunae.fabularium.play.GameDocCategory.WALKTHROUGH -> 3
                            else -> 4
                        }
                    }
                    .thenBy { !it.isIfArchive }
            )
        }

        if (gameSpecificDocs.isNotEmpty() || sortedResources.isNotEmpty()) {
            HorizontalDivider()
            val itemCount = gameSpecificDocs.size + sortedResources.size
            Text(
                text = "Manuals, Maps & Hints ($itemCount)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "IFDB / IF Archive resources & local files",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            gameSpecificDocs.forEach { doc ->
                LocalDocRow(doc = doc, onOpen = { onOpenLocalDoc(File(doc.filePath)) })
            }

            sortedResources.forEach { res ->
                IfdbResourceRow(
                    resource = res,
                    isDownloading = downloadingUrl == res.url,
                    onOpenCached = { path -> onOpenLocalDoc(File(path)) },
                    onOpenWeb = { onOpenRemoteUrl(res.url) },
                    onDownload = onDownloadResource?.let { cb -> { cb(res) } }
                )
            }
        }

        if (extras.tags.isNotEmpty()) {
            HorizontalDivider()
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                extras.tags.take(10).forEach { tag ->
                    AssistChip(onClick = {}, label = { Text(tag) })
                }
            }
        }

        if (collectionDocs.isNotEmpty()) {
            HorizontalDivider()
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showCollectionDocs = !showCollectionDocs }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Folder & Collection Docs (${collectionDocs.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Shared PDFs/manuals from imported DOCS folders",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (showCollectionDocs) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (showCollectionDocs) "Collapse docs" else "Expand docs"
                    )
                }
            }

            if (showCollectionDocs) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    collectionDocs.forEach { doc ->
                        LocalDocRow(doc = doc, onOpen = { onOpenLocalDoc(File(doc.filePath)) })
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalDocRow(
    doc: LocalGameDoc,
    onOpen: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${doc.category.label} • ${doc.relativePath} • ${formatDocSize(doc.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onOpen) {
                Text("Open")
            }
        }
    }
}

@Composable
private fun IfdbResourceRow(
    resource: IfdbResourceLink,
    isDownloading: Boolean,
    onOpenCached: (String) -> Unit,
    onOpenWeb: () -> Unit,
    onDownload: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = resource.category.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (resource.isIfArchive) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = "IF Archive",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (resource.format.isNotBlank()) {
                    Text(
                        text = resource.format.uppercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = resource.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            if (resource.description.isNotBlank()) {
                Text(
                    text = resource.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (resource.cachedLocalPath != null) {
                    FilledTonalButton(onClick = { onOpenCached(resource.cachedLocalPath) }) {
                        Text("Open Offline")
                    }
                } else if (onDownload != null) {
                    FilledTonalButton(onClick = onDownload, enabled = !isDownloading) {
                        if (isDownloading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Saving…")
                        } else {
                            Text("Save Offline")
                        }
                    }
                }
                OutlinedButton(onClick = onOpenWeb) {
                    Text("Open Link")
                }
            }
        }
    }
}

@Composable
fun InAppDocViewerDialog(
    file: File,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val ext = file.extension.lowercase(Locale.ROOT)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { tryLaunchExternalViewer(context, file) }) {
                            Text("External")
                        }
                        TextButton(onClick = onDismiss) {
                            Text("Close")
                        }
                    }
                }
                HorizontalDivider()

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when {
                        ext == "pdf" -> InAppPdfPageViewer(file = file, modifier = Modifier.fillMaxSize())
                        ext == "gmp" -> FileGueMapViewer(file = file, modifier = Modifier.fillMaxSize())
                        ext in INLINE_IMAGE_EXTENSIONS -> ZoomableImageDoc(file = file, modifier = Modifier.fillMaxSize())
                        else -> TextDocReader(file = file, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

@Composable
private fun TextDocReader(file: File, modifier: Modifier = Modifier) {
    val content by produceState<List<String>?>(initialValue = null, file.absolutePath) {
        value = withContext(Dispatchers.IO) {
            readAndChunkTextDoc(file)
        }
    }

    if (content == null) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        val chunks = content ?: emptyList()
        SelectionContainer {
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = modifier,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
            ) {
                items(
                    count = chunks.size,
                    key = { it },
                    contentType = { "doc_chunk" }
                ) { index ->
                    Text(
                        text = chunks[index],
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private fun readAndChunkTextDoc(file: File): List<String> {
    return runCatching {
        val maxBytes = 1_500_000
        val rawText = file.inputStream().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16_384)
            var remaining = maxBytes
            var truncated = false
            while (remaining > 0) {
                val n = input.read(buf, 0, minOf(buf.size, remaining))
                if (n <= 0) break
                out.write(buf, 0, n)
                remaining -= n
            }
            if (remaining == 0 && input.read() != -1) {
                truncated = true
            }
            val decoded = out.toString(Charsets.UTF_8.name())
            if (truncated) "$decoded\n\n[Truncated preview at 1.5 MB]" else decoded
        }
        chunkTextDocForLazyColumn(rawText)
    }.getOrElse { listOf("Could not read file: ${it.message}") }
}

private fun chunkTextDocForLazyColumn(
    text: String,
    maxLinesPerChunk: Int = 40,
    maxCharsPerChunk: Int = 3_200
): List<String> {
    if (text.isEmpty()) return listOf("")
    val chunks = ArrayList<String>()
    val sb = StringBuilder()
    var lineCount = 0
    var pos = 0
    val len = text.length
    while (pos <= len) {
        val nextNewline = if (pos < len) text.indexOf('\n', pos) else -1
        val lineEnd = if (nextNewline >= 0) nextNewline else len
        var lineStart = pos
        // Split extra-long single lines (e.g. minified blobs) so Compose text layout stays bounded.
        while (lineEnd - lineStart > maxCharsPerChunk) {
            if (sb.isNotEmpty()) {
                chunks.add(sb.toString())
                sb.setLength(0)
                lineCount = 0
            }
            chunks.add(text.substring(lineStart, lineStart + maxCharsPerChunk))
            lineStart += maxCharsPerChunk
        }
        val sliceLen = lineEnd - lineStart
        if (sb.isNotEmpty() && (lineCount >= maxLinesPerChunk || sb.length + 1 + sliceLen > maxCharsPerChunk)) {
            chunks.add(sb.toString())
            sb.setLength(0)
            lineCount = 0
        }
        if (lineCount > 0) {
            sb.append('\n')
        }
        sb.append(text, lineStart, lineEnd)
        lineCount++
        if (nextNewline < 0) break
        pos = nextNewline + 1
    }
    if (sb.isNotEmpty() || chunks.isEmpty()) {
        chunks.add(sb.toString())
    }
    return chunks
}

@Composable
private fun ZoomableImageDoc(file: File, modifier: Modifier = Modifier) {
    val image by produceState<ImageBitmap?>(initialValue = null, file.absolutePath) {
        value = withContext(Dispatchers.IO) {
            runCatching { decodeSampledImageBitmap(file, maxDimensionPx = 2048) }.getOrNull()
        }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    if (image == null) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(4.dp))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale > 1f) offset + pan else Offset.Zero
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = image!!,
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        }
    }
}

private fun decodeSampledImageBitmap(file: File, maxDimensionPx: Int = 2048): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        return BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
    }
    var sampleSize = 1
    while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxDimensionPx) {
        sampleSize *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
    }
    return BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
}

private class SynchronizedPdfHandle(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer
) {
    private val lock = Any()

    @Volatile
    private var closed = false

    val pageCount: Int
        get() = synchronized(lock) {
            if (closed) 0 else renderer.pageCount
        }

    fun <T> usePage(index: Int, block: (PdfRenderer.Page) -> T): T? = synchronized(lock) {
        if (closed || renderer.pageCount <= 0) return null
        val clamped = index.coerceIn(0, renderer.pageCount - 1)
        renderer.openPage(clamped).use(block)
    }

    fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }
}

@Composable
private fun InAppPdfPageViewer(file: File, modifier: Modifier = Modifier) {
    var pageIndex by remember(file.absolutePath) { mutableIntStateOf(0) }
    var pageCount by remember(file.absolutePath) { mutableIntStateOf(0) }
    var renderedBitmap by remember(file.absolutePath) { mutableStateOf<ImageBitmap?>(null) }
    var errorMsg by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var rendererState by remember(file.absolutePath) { mutableStateOf<SynchronizedPdfHandle?>(null) }

    androidx.compose.runtime.LaunchedEffect(file.absolutePath) {
        var pendingClose: SynchronizedPdfHandle? = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    try {
                        SynchronizedPdfHandle(pfd, PdfRenderer(pfd)).also { pendingClose = it }
                    } catch (t: Throwable) {
                        runCatching { pfd.close() }
                        throw t
                    }
                }.getOrNull()
            }
            pendingClose = null
            if (loaded != null) {
                rendererState = loaded
                pageCount = loaded.pageCount
            } else {
                errorMsg = "Could not open PDF document."
            }
        } finally {
            pendingClose?.close()
        }
    }

    DisposableEffect(rendererState) {
        val handle = rendererState
        onDispose {
            handle?.close()
        }
    }

    androidx.compose.runtime.LaunchedEffect(rendererState, pageIndex) {
        val handle = rendererState ?: return@LaunchedEffect
        if (handle.pageCount <= 0) return@LaunchedEffect
        renderedBitmap = withContext(Dispatchers.IO) {
            runCatching {
                handle.usePage(pageIndex) { page ->
                    val maxW = 1440f
                    val scale = (maxW / page.width.coerceAtLeast(1)).coerceIn(1f, 3f)
                    val w = (page.width * scale).toInt().coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(AndroidColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp.asImageBitmap()
                }
            }.getOrNull()
        }
    }

    Column(modifier = modifier) {
        if (errorMsg != null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
            }
        } else {
            var scale by remember(pageIndex) { mutableFloatStateOf(1f) }
            var offset by remember(pageIndex) { mutableStateOf(Offset.Zero) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .pointerInput(pageIndex) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 4f)
                            offset = if (scale > 1f) offset + pan else Offset.Zero
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val bmp = renderedBitmap
                if (bmp == null) {
                    CircularProgressIndicator()
                } else {
                    Image(
                        bitmap = bmp,
                        contentDescription = "${file.name} page ${pageIndex + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }
            }
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { if (pageIndex > 0) pageIndex-- },
                    enabled = pageIndex > 0
                ) { Text("Previous") }
                Text(
                    text = if (pageCount > 0) "Page ${pageIndex + 1} / $pageCount" else "Loading…",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(
                    onClick = { if (pageIndex + 1 < pageCount) pageIndex++ },
                    enabled = pageIndex + 1 < pageCount
                ) { Text("Next") }
            }
        }
    }
}

@Composable
fun InGameDocsDialog(
    ifid: String,
    storyFilePath: String,
    gameTitle: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var previewFile by remember { mutableStateOf<File?>(null) }

    val loaded by produceState(
        initialValue = emptyList<LocalGameDoc>() to GameIfdbExtras(),
        ifid,
        storyFilePath
    ) {
        value = withContext(Dispatchers.IO) {
            val dataDirs = ifid.takeIf { it.isNotBlank() }?.let {
                FabulariumStorageManager.listExistingGameDataDirs(context, it)
            }.orEmpty()
            val extras = dataDirs.firstNotNullOfOrNull { dir ->
                File(dir, "ifdb_extras.json")
                    .takeIf { it.isFile }
                    ?.let { f ->
                        runCatching {
                            com.luxlunae.fabularium.play.IfdbExtrasJsonCodec.decode(f.readText(Charsets.UTF_8))
                        }.getOrNull()
                    }
            } ?: GameIfdbExtras()
            val docs = LocalGameDocsScanner.scanForGame(storyFilePath, gameTitle, dataDirs)
            docs to extras
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Docs, Maps & Hints") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val (docs, extras) = loaded
                if (docs.isEmpty() && extras.isEmpty) {
                    Text(
                        text = "No local DOCS files or IFDB/IF Archive manuals were found for this story yet. Tap 'IFDB Info' in the library to fetch online metadata & links.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    GameDocsAndResourcesSection(
                        localDocs = docs,
                        extras = extras,
                        downloadingUrl = null,
                        onOpenLocalDoc = { f ->
                            openLocalDocument(context, f) { previewFile = it }
                        },
                        onOpenRemoteUrl = { url ->
                            scope.launch { runCatching { uriHandler.openUri(url) } }
                        },
                        onDownloadResource = null
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )

    previewFile?.let { f ->
        InAppDocViewerDialog(file = f, onDismiss = { previewFile = null })
    }
}

private fun formatDocSize(bytes: Long): String {
    return when {
        bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
