package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.library.AudioMetadataPayload
import com.example.library.ExportAudioFormat
import com.example.library.ExportSettings
import com.example.library.MetadataArtworkManager
import com.example.library.TrackCategory
import com.example.library.TrackEntity
import com.example.ui.StudioViewModel
import com.example.ui.components.ChromeGlassCard
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.LocalStudioColors
import java.io.File

private enum class LibraryTabSection {
    FINALS,
    SOURCE_TAKES,
    DRAFTS,
    TRASH
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalLibraryScreen(
    viewModel: StudioViewModel,
    strings: StudioStrings,
    language: AppLanguage
) {
    val context = LocalContext.current
    val ext = LocalStudioColors.current
    val isBurmese = language == AppLanguage.BURMESE

    val activeTracks by viewModel.activeTracks.collectAsStateWithLifecycle()
    val trashedTracks by viewModel.trashedTracks.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val hardwareInfo by viewModel.sourceHardwareInfo.collectAsStateWithLifecycle()
    val isPreviewPlaying by viewModel.isPreviewPlaying.collectAsStateWithLifecycle()

    var selectedSection by remember { mutableStateOf(LibraryTabSection.FINALS) }
    var selectedFolderFilter by remember { mutableStateOf<String?>(null) }
    var selectedGenreFilter by remember { mutableStateOf<String?>(null) }
    var selectedStyleFilter by remember { mutableStateOf<String?>(null) }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    var editingTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var exportingTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var trimmingTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var movingTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var renamingTrack by remember { mutableStateOf<TrackEntity?>(null) }

    val baseList = when (selectedSection) {
        LibraryTabSection.FINALS -> activeTracks.filter { it.category == TrackCategory.FINAL_RECORDING }
        LibraryTabSection.SOURCE_TAKES -> activeTracks.filter { it.category == TrackCategory.SOURCE_TAKE }
        LibraryTabSection.DRAFTS -> activeTracks.filter { it.category == TrackCategory.DRAFT }
        LibraryTabSection.TRASH -> trashedTracks
    }

    val filteredList = remember(baseList, selectedFolderFilter, selectedGenreFilter, selectedStyleFilter) {
        baseList.filter { tr ->
            (selectedFolderFilter == null || tr.folderId == selectedFolderFilter) &&
                (selectedGenreFilter == null || tr.genre == selectedGenreFilter) &&
                (selectedStyleFilter == null || tr.coverStyle == selectedStyleFilter)
        }
    }

    val genres = remember(activeTracks) { activeTracks.map { it.genre }.distinct().filter { it.isNotBlank() } }
    val styles = remember(activeTracks) { activeTracks.map { it.coverStyle }.distinct().filter { it.isNotBlank() } }

    fun shareTrack(track: TrackEntity) {
        val file = File(track.filePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = when (track.formatExt.uppercase()) {
            "AAC", "M4A" -> "audio/mp4"
            "MP3" -> "audio/mpeg"
            else -> "audio/wav"
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, track.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share / Nearby Share Audio"))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Storage Hygiene Card
        item {
            ChromeGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.storageHygieneTitle, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${storageStats.availableDeviceMb} MB free",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (storageStats.lowSpaceWarning) ext.warnAmber else ext.safeEmerald
                    )
                }

                if (storageStats.lowSpaceWarning) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = ext.warnAmber, modifier = Modifier.size(16.dp))
                        Text(strings.lowSpaceWarning, style = MaterialTheme.typography.bodyMedium, color = ext.warnAmber)
                    }
                }

                Text(
                    "Finals: ${storageStats.finalsBytes / 1024} KB • Source Takes: ${storageStats.sourceTakesBytes / 1024} KB • Drafts: ${storageStats.draftsBytes / 1024} KB • Temp: ${storageStats.disposableTempBytes / 1024} KB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = { viewModel.cleanDisposableTempStorage() },
                    modifier = Modifier.testTag("clean_temp_storage_button")
                ) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.cleanTempOnly)
                }
            }
        }

        // 2. Title-only Search, Folders & Filters
        item {
            ChromeGlassCard {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    label = { Text(strings.searchByTitleHint) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_title_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = selectedFolderFilter == null,
                        onClick = { selectedFolderFilter = null },
                        label = { Text("All Folders") }
                    )
                    folders.forEach { fld ->
                        FilterChip(
                            selected = selectedFolderFilter == fld.id,
                            onClick = {
                                selectedFolderFilter = if (selectedFolderFilter == fld.id) null else fld.id
                            },
                            leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(fld.name) }
                        )
                    }
                    OutlinedButton(
                        onClick = { showNewFolderDialog = true },
                        modifier = Modifier.testTag("create_folder_button")
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.newFolder)
                    }
                }

                if (genres.isNotEmpty() || styles.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        genres.forEach { g ->
                            FilterChip(
                                selected = selectedGenreFilter == g,
                                onClick = { selectedGenreFilter = if (selectedGenreFilter == g) null else g },
                                label = { Text(g) }
                            )
                        }
                        styles.forEach { s ->
                            FilterChip(
                                selected = selectedStyleFilter == s,
                                onClick = { selectedStyleFilter = if (selectedStyleFilter == s) null else s },
                                label = { Text(s) }
                            )
                        }
                    }
                }
            }
        }

        // 3. Strict Separation Tabs: Finals | Source Takes | Drafts | Trash
        item {
            TabRow(selectedTabIndex = selectedSection.ordinal) {
                Tab(
                    selected = selectedSection == LibraryTabSection.FINALS,
                    onClick = { selectedSection = LibraryTabSection.FINALS },
                    text = { Text(if (isBurmese) "အချော" else "Finals", maxLines = 1) }
                )
                Tab(
                    selected = selectedSection == LibraryTabSection.SOURCE_TAKES,
                    onClick = { selectedSection = LibraryTabSection.SOURCE_TAKES },
                    text = { Text(if (isBurmese) "မူရင်းTake" else "Takes", maxLines = 1) }
                )
                Tab(
                    selected = selectedSection == LibraryTabSection.DRAFTS,
                    onClick = { selectedSection = LibraryTabSection.DRAFTS },
                    text = { Text(if (isBurmese) "မူကြမ်း" else "Drafts", maxLines = 1) }
                )
                Tab(
                    selected = selectedSection == LibraryTabSection.TRASH,
                    onClick = { selectedSection = LibraryTabSection.TRASH },
                    text = { Text(if (isBurmese) "အမှိုက်ပုံး" else "Trash", maxLines = 1) }
                )
            }
        }

        // 4. Track List or Empty State
        if (filteredList.isEmpty()) {
            item {
                ChromeGlassCard {
                    Text(
                        text = if (isBurmese) {
                            "ဤအပိုင်းတွင် အသံဖိုင်မရှိသေးပါ။ Studio Tab တွင် အသံသွင်းပါ သို့မဟုတ် AI Cover & Mix တွင် Final Mix သိမ်းဆည်းပါ။"
                        } else {
                            "No audio files in this section yet. Record a Source Take in Studio or save a Mastered Mix in AI Cover & Mix."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filteredList, key = { it.id }) { track ->
                LibraryTrackCard(
                    track = track,
                    isPlaying = isPreviewPlaying,
                    onPlay = { viewModel.playLibraryTrack(track) },
                    onStop = { viewModel.stopLibraryPlayback() },
                    onEditMeta = { editingTrack = track },
                    onExport = { exportingTrack = track },
                    onTrim = { trimmingTrack = track },
                    onRename = { renamingTrack = track },
                    onDuplicate = { viewModel.duplicateTrack(track) },
                    onMove = { movingTrack = track },
                    onShare = { shareTrack(track) },
                    onDelete = {
                        if (track.isTrashed) viewModel.permanentlyDeleteTrack(track)
                        else viewModel.softDeleteTrack(track.id)
                    },
                    onRestore = { viewModel.restoreTrack(track.id) }
                )
            }
        }
    }

    // Create Folder Dialog
    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text(strings.newFolder) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.createFolder(newFolderName)
                    newFolderName = ""
                    showNewFolderDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    // Rename Dialog
    renamingTrack?.let { tr ->
        var newName by remember(tr.id) { mutableStateOf(tr.title) }
        AlertDialog(
            onDismissRequest = { renamingTrack = null },
            title = { Text("Rename Track") },
            text = {
                OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameTrack(tr, newName)
                    renamingTrack = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingTrack = null }) { Text(strings.cancel) }
            }
        )
    }

    // Move to Folder Dialog
    movingTrack?.let { tr ->
        AlertDialog(
            onDismissRequest = { movingTrack = null },
            title = { Text("Move to Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        viewModel.moveTrackToFolder(tr.id, null)
                        movingTrack = null
                    }) { Text("Root (No Folder)") }
                    folders.forEach { fld ->
                        TextButton(onClick = {
                            viewModel.moveTrackToFolder(tr.id, fld.id)
                            movingTrack = null
                        }) { Text(fld.name) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { movingTrack = null }) { Text(strings.cancel) }
            }
        )
    }

    // Trim Dialog
    trimmingTrack?.let { tr ->
        var range by remember(tr.id) { mutableStateOf(0.0f..1.0f) }
        AlertDialog(
            onDismissRequest = { trimmingTrack = null },
            title = { Text("Non-Destructive Trim: ${tr.title}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Range: ${(range.start * 100).toInt()}% – ${(range.endInclusive * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall
                    )
                    RangeSlider(
                        value = range,
                        onValueChange = { range = it },
                        valueRange = 0f..1f
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.trimTrack(tr, range.start, range.endInclusive)
                    trimmingTrack = null
                }) { Text("Apply Trim") }
            },
            dismissButton = {
                TextButton(onClick = { trimmingTrack = null }) { Text(strings.cancel) }
            }
        )
    }

    // Metadata & Artwork Editor (with Photo Picker, Camera, AI Preset & Crop/Edit)
    editingTrack?.let { tr ->
        MetadataAndArtworkDialog(
            track = tr,
            onDismiss = { editingTrack = null },
            onSave = { meta, uri, drawableRes, zoom, rot ->
                viewModel.updateTrackMetadataAndArtwork(tr, meta, uri, drawableRes, zoom, rot)
                editingTrack = null
            }
        )
    }

    // Authentic Audio Export Dialog (with Honest 24-bit/48kHz Studio Gate)
    exportingTrack?.let { tr ->
        AudioExportDialog(
            track = tr,
            supportsGenuine24Bit48k = hardwareInfo.supportsGenuine24Bit48kStudio,
            strings = strings,
            onDismiss = { exportingTrack = null },
            onExport = { settings ->
                val artBytes = tr.artworkUri?.let { uriStr ->
                    runCatching {
                        context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { it.readBytes() }
                    }.getOrNull()
                }
                viewModel.exportTrackAudio(tr, settings, artBytes)
                exportingTrack = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryTrackCard(
    track: TrackEntity,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onEditMeta: () -> Unit,
    onExport: () -> Unit,
    onTrim: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onMove: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onRestore: () -> Unit
) {
    val ext = LocalStudioColors.current
    val fallbackRes = when (track.drawableResName) {
        "img_cover_myanmar_classic" -> R.drawable.img_cover_myanmar_classic
        "img_cover_acoustic" -> R.drawable.img_cover_acoustic
        else -> R.drawable.img_cover_pop_studio
    }

    ChromeGlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!track.artworkUri.isNullOrBlank()) {
                AsyncImage(
                    model = Uri.parse(track.artworkUri),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                Image(
                    painter = painterResource(id = fallbackRes),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    track.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${track.artist} • ${track.album} • ${track.dateIso}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${track.formatExt} • ${track.bitDepth}-bit/${track.sampleRateHz / 1000.0}kHz • ${track.tempoBpm} BPM • ${track.musicalKey}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.accentCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = if (isPlaying) onStop else onPlay) {
                Icon(if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = "Play/Stop")
            }
            if (!track.isTrashed) {
                IconButton(onClick = onEditMeta) {
                    Icon(Icons.Default.Image, contentDescription = "Metadata & Artwork")
                }
                IconButton(onClick = onExport) {
                    Icon(Icons.Default.FileDownload, contentDescription = "Export Audio", tint = ext.accentCyan)
                }
                IconButton(onClick = onTrim) {
                    Icon(Icons.Default.ContentCut, contentDescription = "Trim")
                }
                IconButton(onClick = onRename) {
                    Icon(Icons.Default.Edit, contentDescription = "Rename")
                }
                IconButton(onClick = onDuplicate) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate")
                }
                IconButton(onClick = onMove) {
                    Icon(Icons.Default.DriveFileMove, contentDescription = "Move to Folder")
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Default.Share, contentDescription = "Share / Nearby Share")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Move to Trash", tint = ext.recordCrimson)
                }
            } else {
                IconButton(onClick = onRestore) {
                    Icon(Icons.Default.RestoreFromTrash, contentDescription = "Restore", tint = ext.safeEmerald)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteForever, contentDescription = "Delete Forever", tint = ext.recordCrimson)
                }
            }
        }
    }
}

@Composable
private fun MetadataAndArtworkDialog(
    track: TrackEntity,
    onDismiss: () -> Unit,
    onSave: (AudioMetadataPayload, Uri?, Int?, Float, Float) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(track.title) }
    var artist by remember { mutableStateOf(track.artist) }
    var album by remember { mutableStateOf(track.album) }
    var dateIso by remember { mutableStateOf(track.dateIso) }
    var aiStyle by remember { mutableStateOf(track.aiStyle) }
    var instruments by remember { mutableStateOf(track.instrumentsCsv) }
    var bpmText by remember { mutableStateOf(track.tempoBpm.toString()) }
    var musicalKey by remember { mutableStateOf(track.musicalKey) }
    var quality by remember { mutableStateOf(track.qualityLabel) }

    var pickedUri by remember { mutableStateOf(track.artworkUri?.let { Uri.parse(it) }) }
    var pickedDrawableRes by remember { mutableStateOf<Int?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var cropZoom by remember { mutableFloatStateOf(1f) }
    var cropRotation by remember { mutableFloatStateOf(0f) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedUri = uri
            pickedDrawableRes = null
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        if (ok && pendingCameraUri != null) {
            pickedUri = pendingCameraUri
            pickedDrawableRes = null
        }
    }

    val camPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val (_, uri) = MetadataArtworkManager.createCameraOutputUri(context)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Metadata & Cover Artwork") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Artwork Preview with Crop/Rotate transform
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (pickedUri != null) {
                        AsyncImage(
                            model = pickedUri,
                            contentDescription = "Cover Preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(scaleX = cropZoom, scaleY = cropZoom, rotationZ = cropRotation)
                        )
                    } else {
                        Image(
                            painter = painterResource(id = pickedDrawableRes ?: R.drawable.img_cover_pop_studio),
                            contentDescription = "Cover Preset",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(scaleX = cropZoom, scaleY = cropZoom, rotationZ = cropRotation)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Gallery")
                    }
                    OutlinedButton(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                val (_, uri) = MetadataArtworkManager.createCameraOutputUri(context)
                                pendingCameraUri = uri
                                cameraLauncher.launch(uri)
                            } else {
                                camPermLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Camera")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = pickedDrawableRes == R.drawable.img_cover_myanmar_classic,
                        onClick = { pickedUri = null; pickedDrawableRes = R.drawable.img_cover_myanmar_classic },
                        label = { Text("AI Saung") }
                    )
                    FilterChip(
                        selected = pickedDrawableRes == R.drawable.img_cover_pop_studio,
                        onClick = { pickedUri = null; pickedDrawableRes = R.drawable.img_cover_pop_studio },
                        label = { Text("AI Chrome") }
                    )
                    FilterChip(
                        selected = pickedDrawableRes == R.drawable.img_cover_acoustic,
                        onClick = { pickedUri = null; pickedDrawableRes = R.drawable.img_cover_acoustic },
                        label = { Text("AI Guitar") }
                    )
                }
                Text("Crop Zoom (${String.format("%.1fx", cropZoom)}) & Rotate (${cropRotation.toInt()}°)", style = MaterialTheme.typography.labelSmall)
                Slider(value = cropZoom, onValueChange = { cropZoom = it }, valueRange = 1f..2.5f)
                Slider(value = cropRotation, onValueChange = { cropRotation = it }, valueRange = 0f..270f, steps = 2)

                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artist") }, singleLine = true)
                OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Album") }, singleLine = true)
                OutlinedTextField(value = dateIso, onValueChange = { dateIso = it }, label = { Text("Date") }, singleLine = true)
                OutlinedTextField(value = aiStyle, onValueChange = { aiStyle = it }, label = { Text("AI Style") }, singleLine = true)
                OutlinedTextField(value = instruments, onValueChange = { instruments = it }, label = { Text("Instruments") }, singleLine = true)
                OutlinedTextField(value = bpmText, onValueChange = { bpmText = it }, label = { Text("Tempo BPM") }, singleLine = true)
                OutlinedTextField(value = musicalKey, onValueChange = { musicalKey = it }, label = { Text("Key") }, singleLine = true)
                OutlinedTextField(value = quality, onValueChange = { quality = it }, label = { Text("Quality") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    AudioMetadataPayload(
                        title = title,
                        artist = artist,
                        album = album,
                        dateIso = dateIso,
                        genre = track.genre,
                        aiStyle = aiStyle,
                        instrumentsCsv = instruments,
                        tempoBpm = bpmText.toIntOrNull() ?: track.tempoBpm,
                        musicalKey = musicalKey,
                        qualityLabel = quality
                    ),
                    pickedUri,
                    pickedDrawableRes,
                    cropZoom,
                    cropRotation
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioExportDialog(
    track: TrackEntity,
    supportsGenuine24Bit48k: Boolean,
    strings: StudioStrings,
    onDismiss: () -> Unit,
    onExport: (ExportSettings) -> Unit
) {
    val ext = LocalStudioColors.current
    val autoName = remember(track.id) {
        MetadataArtworkManager.buildAutoFileName(
            AudioMetadataPayload(
                title = track.title,
                artist = track.artist,
                album = track.album,
                dateIso = track.dateIso,
                genre = track.genre,
                aiStyle = track.aiStyle,
                instrumentsCsv = track.instrumentsCsv,
                tempoBpm = track.tempoBpm,
                musicalKey = track.musicalKey,
                qualityLabel = track.qualityLabel
            )
        )
    }

    var format by remember { mutableStateOf(ExportAudioFormat.WAV) }
    var bitrateKbps by remember { mutableIntStateOf(256) }
    var sampleRateHz by remember { mutableIntStateOf(44100) }
    var bitDepth by remember { mutableIntStateOf(16) }
    var stereo by remember { mutableStateOf(true) }
    var fileName by remember { mutableStateOf(autoName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.exportAudio) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("Output Filename") },
                    singleLine = true
                )

                Text("Format", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportAudioFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = format == fmt,
                            onClick = { format = fmt },
                            label = { Text(fmt.name) }
                        )
                    }
                }

                if (format != ExportAudioFormat.WAV) {
                    Text("Bitrate (kbps)", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(128, 192, 256, 320).forEach { br ->
                            FilterChip(
                                selected = bitrateKbps == br,
                                onClick = { bitrateKbps = br },
                                label = { Text("${br}k") }
                            )
                        }
                    }
                }

                Text("Sample Rate & Bit Depth (Honest Quality Gate)", style = MaterialTheme.typography.labelLarge)
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = (if (supportsGenuine24Bit48k) ext.safeEmerald else ext.warnAmber).copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!supportsGenuine24Bit48k) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = ext.warnAmber, modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = if (supportsGenuine24Bit48k) strings.studio24BitUnlocked else strings.studio24BitLocked,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = sampleRateHz == 44100 && bitDepth == 16,
                        onClick = { sampleRateHz = 44100; bitDepth = 16 },
                        label = { Text("16-bit / 44.1 kHz") }
                    )
                    FilterChip(
                        selected = sampleRateHz == 48000 && bitDepth == 24,
                        enabled = supportsGenuine24Bit48k,
                        onClick = { sampleRateHz = 48000; bitDepth = 24 },
                        label = { Text("24-bit / 48 kHz Studio") }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Stereo Output (off = Mono)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = stereo, onCheckedChange = { stereo = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onExport(
                        ExportSettings(
                            format = format,
                            bitrateKbps = bitrateKbps,
                            sampleRateHz = sampleRateHz,
                            bitDepth = bitDepth,
                            stereo = stereo,
                            customFileName = fileName
                        )
                    )
                },
                modifier = Modifier.testTag("confirm_audio_export_button")
            ) {
                Text("Export ${format.name}")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } }
    )
}
