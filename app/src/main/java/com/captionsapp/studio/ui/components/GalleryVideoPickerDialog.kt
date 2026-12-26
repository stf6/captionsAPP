package com.captionsapp.studio.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.captionsapp.studio.engine.GalleryFolderBucket
import com.captionsapp.studio.engine.GalleryVideoItem
import com.captionsapp.studio.engine.MediaGalleryLoader
import com.captionsapp.studio.ui.theme.BgDark
import com.captionsapp.studio.ui.theme.BorderDark
import com.captionsapp.studio.ui.theme.PanelAlt
import com.captionsapp.studio.ui.theme.PanelDark
import com.captionsapp.studio.ui.theme.PinkAccent
import com.captionsapp.studio.ui.theme.TextMuted
import com.captionsapp.studio.ui.theme.TextPrimary
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private fun requiredGalleryPermissions(): Array<String> {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

private fun hasVideoGalleryPermission(context: Context): Boolean {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
            val full = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ==
                PackageManager.PERMISSION_GRANTED
            val partial = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) ==
                PackageManager.PERMISSION_GRANTED
            full || partial
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ==
                PackageManager.PERMISSION_GRANTED
        }
        else -> {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }
}

private fun formatDurationShort(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return if (mins >= 60L) {
        val hrs = mins / 60L
        val remMin = mins % 60L
        "%d:%02d:%02d".format(hrs, remMin, secs)
    } else {
        "%d:%02d".format(mins, secs)
    }
}

private fun resolutionBadge(width: Int, height: Int): String? {
    val shortSide = minOf(width, height)
    return when {
        shortSide >= 2000 -> "4K"
        shortSide >= 1000 -> "1080p"
        shortSide >= 700 -> "720p"
        else -> null
    }
}

// CapCut-style full-screen visual Gallery Video Picker with fast MediaStore thumbnails,
// album folder tabs, numbered multi-select (1, 2, 3...), persistent folder + scroll memory, and System Files fallback.
@Composable
fun GalleryVideoPickerDialog(
    multiSelect: Boolean,
    title: String,
    confirmLabelPrefix: String = "Import",
    onDismiss: () -> Unit,
    onFallbackSystemPicker: () -> Unit,
    onConfirmSelection: (List<Uri>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedMemory = remember(context) { MediaGalleryLoader.loadPickerMemory(context) }

    var permissionGranted by remember { mutableStateOf(hasVideoGalleryPermission(context)) }
    var askedOnce by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var reloadTrigger by remember { mutableIntStateOf(0) }

    var allVideos by remember { mutableStateOf<List<GalleryVideoItem>>(emptyList()) }
    var folders by remember { mutableStateOf<List<GalleryFolderBucket>>(emptyList()) }
    var selectedFolder by remember { mutableStateOf(savedMemory.folderName) }
    var hasRestoredInitialScroll by remember { mutableStateOf(false) }
    val selectedUris = remember { mutableStateListOf<Uri>() }

    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = savedMemory.firstVisibleItemIndex,
        initialFirstVisibleItemScrollOffset = savedMemory.firstVisibleItemScrollOffset
    )

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionGranted = hasVideoGalleryPermission(context)
        if (permissionGranted) reloadTrigger += 1
    }

    LaunchedEffect(Unit) {
        if (!permissionGranted && !askedOnce) {
            askedOnce = true
            permissionLauncher.launch(requiredGalleryPermissions())
        }
    }

    LaunchedEffect(permissionGranted, reloadTrigger) {
        if (!permissionGranted) return@LaunchedEffect
        isLoading = true
        val (items, buckets) = MediaGalleryLoader.loadDeviceVideos(context)
        allVideos = items
        folders = buckets
        if (buckets.none { it.name == selectedFolder }) {
            selectedFolder = "All"
        }
        isLoading = false
    }

    val filteredVideos = remember(allVideos, selectedFolder) {
        if (selectedFolder == "All") allVideos
        else allVideos.filter { it.bucketName == selectedFolder }
    }

    // Restore exact saved scroll position once items for the remembered folder are populated
    LaunchedEffect(isLoading, filteredVideos.size) {
        if (!isLoading && filteredVideos.isNotEmpty() && !hasRestoredInitialScroll) {
            hasRestoredInitialScroll = true
            if (selectedFolder == savedMemory.folderName && savedMemory.firstVisibleItemIndex > 0) {
                val targetIdx = savedMemory.firstVisibleItemIndex.coerceIn(0, filteredVideos.lastIndex)
                gridState.scrollToItem(targetIdx, savedMemory.firstVisibleItemScrollOffset)
            }
        }
    }

    // Continuously remember current folder & scroll position as the user browses
    LaunchedEffect(gridState, selectedFolder, hasRestoredInitialScroll) {
        if (!hasRestoredInitialScroll) return@LaunchedEffect
        snapshotFlow {
            gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
        }
            .distinctUntilChanged()
            .collectLatest { (idx, offset) ->
                MediaGalleryLoader.savePickerMemory(context, selectedFolder, idx, offset)
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (hasRestoredInitialScroll) {
                MediaGalleryLoader.savePickerMemory(
                    context = context,
                    folderName = selectedFolder,
                    firstVisibleItemIndex = gridState.firstVisibleItemIndex,
                    firstVisibleItemScrollOffset = gridState.firstVisibleItemScrollOffset
                )
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .systemBarsPadding(),
            color = BgDark
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Bar
                Surface(
                    color = PanelDark,
                    border = BorderStroke(1.dp, BorderDark)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(PanelAlt)
                                    .border(1.dp, BorderDark, RoundedCornerShape(8.dp))
                                    .clickable { onDismiss() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary, modifier = Modifier.size(18.dp))
                            }
                            Column {
                                Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (permissionGranted) "${allVideos.size} videos • $selectedFolder" else "Video access required for thumbnails",
                                    color = TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (permissionGranted) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(PanelAlt)
                                        .border(1.dp, BorderDark, RoundedCornerShape(8.dp))
                                        .clickable { reloadTrigger += 1 },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = TextMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onFallbackSystemPicker()
                                },
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, BorderDark),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = PanelAlt,
                                    contentColor = TextPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("System Files", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Folder Filter Row
                if (permissionGranted && folders.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PanelDark.copy(alpha = 0.65f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        items(folders, key = { it.name }) { bucket ->
                            val active = bucket.name == selectedFolder
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (active) PinkAccent.copy(alpha = 0.22f) else PanelAlt)
                                    .border(
                                        1.dp,
                                        if (active) PinkAccent else BorderDark,
                                        RoundedCornerShape(999.dp)
                                    )
                                    .clickable {
                                        if (selectedFolder != bucket.name) {
                                            selectedFolder = bucket.name
                                            MediaGalleryLoader.savePickerMemory(context, bucket.name, 0, 0)
                                            scope.launch { gridState.scrollToItem(0, 0) }
                                        }
                                    }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "${bucket.name} (${bucket.count})",
                                    color = if (active) PinkAccent else TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                // Main Content Area
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        !permissionGranted -> {
                            Surface(
                                color = PanelDark,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, BorderDark),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(Icons.Default.Movie, contentDescription = null, tint = PinkAccent, modifier = Modifier.size(38.dp))
                                    Text(
                                        text = "Allow Gallery Access for Video Thumbnails",
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "CaptionsAPP reads your local video gallery directly so every clip displays a real preview thumbnail with instant folder filtering and numbered multi-select.",
                                        color = TextMuted,
                                        fontSize = 12.sp
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            onClick = { permissionLauncher.launch(requiredGalleryPermissions()) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = PinkAccent,
                                                contentColor = Color(0xFF130B12)
                                            )
                                        ) {
                                            Text("Allow Video Access", fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                onDismiss()
                                                onFallbackSystemPicker()
                                            }
                                        ) {
                                            Text("System Files", color = TextPrimary)
                                        }
                                    }
                                }
                            }
                        }

                        isLoading -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(color = PinkAccent, modifier = Modifier.size(32.dp))
                                Text("Loading video thumbnails…", color = TextMuted, fontSize = 12.sp)
                            }
                        }

                        filteredVideos.isEmpty() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Movie, contentDescription = null, tint = TextMuted, modifier = Modifier.size(34.dp))
                                Text("No videos found in this folder.", color = TextMuted, fontSize = 13.sp)
                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onFallbackSystemPicker()
                                    }
                                ) {
                                    Text("Browse System Files", color = PinkAccent)
                                }
                            }
                        }

                        else -> {
                            LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Adaptive(minSize = 114.dp),
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                contentPadding = PaddingValues(bottom = 12.dp)
                            ) {
                                items(filteredVideos, key = { it.id }) { item ->
                                    val orderIndex = selectedUris.indexOf(item.uri)
                                    val isSelected = orderIndex >= 0

                                    GalleryVideoTile(
                                        item = item,
                                        isSelected = isSelected,
                                        selectionOrder = if (multiSelect && isSelected) orderIndex + 1 else null,
                                        onToggle = {
                                            if (multiSelect) {
                                                if (isSelected) selectedUris.remove(item.uri)
                                                else selectedUris.add(item.uri)
                                            } else {
                                                selectedUris.clear()
                                                selectedUris.add(item.uri)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Selection Bar
                Surface(
                    color = PanelDark,
                    border = BorderStroke(1.dp, BorderDark)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (selectedUris.isEmpty()) "Tap videos to select" else "${selectedUris.size} selected",
                                color = if (selectedUris.isEmpty()) TextMuted else TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (selectedUris.isNotEmpty()) {
                                CompactGhostButton("Clear") { selectedUris.clear() }
                            }
                        }

                        Button(
                            onClick = {
                                val chosen = selectedUris.toList()
                                if (chosen.isNotEmpty()) {
                                    MediaGalleryLoader.savePickerMemory(
                                        context = context,
                                        folderName = selectedFolder,
                                        firstVisibleItemIndex = gridState.firstVisibleItemIndex,
                                        firstVisibleItemScrollOffset = gridState.firstVisibleItemScrollOffset
                                    )
                                    onConfirmSelection(chosen)
                                }
                            },
                            enabled = selectedUris.isNotEmpty(),
                            shape = RoundedCornerShape(9.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PinkAccent,
                                contentColor = Color(0xFF130B12)
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = if (multiSelect) {
                                    if (selectedUris.isEmpty()) confirmLabelPrefix
                                    else "$confirmLabelPrefix ${selectedUris.size} Clip${if (selectedUris.size == 1) "" else "s"}"
                                } else {
                                    confirmLabelPrefix
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryVideoTile(
    item: GalleryVideoItem,
    isSelected: Boolean,
    selectionOrder: Int?,
    onToggle: () -> Unit
) {
    val context = LocalContext.current
    var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(MediaGalleryLoader.getCachedThumbnail(item.id)) }

    LaunchedEffect(item.id) {
        if (bitmap == null || bitmap?.isRecycled == true) {
            bitmap = MediaGalleryLoader.loadThumbnail(context, item)
        }
    }

    val resTag = remember(item.width, item.height) { resolutionBadge(item.width, item.height) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.82f)
            .clip(RoundedCornerShape(9.dp))
            .background(PanelAlt)
            .border(
                width = if (isSelected) 2.5.dp else 1.dp,
                color = if (isSelected) PinkAccent else BorderDark,
                shape = RoundedCornerShape(9.dp)
            )
            .clickable { onToggle() }
    ) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Movie, contentDescription = null, tint = TextMuted.copy(alpha = 0.45f), modifier = Modifier.size(26.dp))
            }
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PinkAccent.copy(alpha = 0.16f))
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                    )
                )
        )

        if (resTag != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(resTag, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(23.dp)
                .clip(CircleShape)
                .background(if (isSelected) PinkAccent else Color.Black.copy(alpha = 0.48f))
                .border(1.5.dp, if (isSelected) PinkAccent else Color.White.copy(alpha = 0.75f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (isSelected) {
                if (selectionOrder != null) {
                    Text(
                        text = "$selectionOrder",
                        color = Color(0xFF130B12),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                } else {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF130B12), modifier = Modifier.size(14.dp))
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = item.displayName,
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = formatDurationShort(item.durationMs),
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
