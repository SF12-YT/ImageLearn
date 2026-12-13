package com.sf12.imagelearn

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.sf12.imagelearn.data.*
import com.sf12.imagelearn.recognition.ConceptRecognitionRepository
import com.sf12.imagelearn.recognition.ConceptMatch
import com.sf12.imagelearn.recognition.ConceptEvaluationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ImageLearnApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImageLearnApp() {
    val context = LocalContext.current
    val view = LocalView.current
    val darkTheme = isSystemInDarkTheme()
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && darkTheme -> dynamicDarkColorScheme(context)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicLightColorScheme(context)
        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }
    SideEffect {
        val window = (context as? Activity)?.window
        if (window != null) {
            window.statusBarColor = colorScheme.surface.toArgb()
            window.navigationBarColor = colorScheme.surface.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    val dao = remember { ImageLearnDatabase.get(context).dao() }
    val importer = remember { ImageImportRepository(context, dao) }
    val exporter = remember { DatasetExportRepository(context, dao) }
    val recogniser = remember { ConceptRecognitionRepository(context) }
    val images by dao.observeImages().collectAsState(initial = emptyList())
    val concepts by dao.observeConcepts().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var status by remember { mutableStateOf("Your image workspace is ready.") }
    var showNewConcept by remember { mutableStateOf(false) }
    var conceptName by remember { mutableStateOf("") }
    var selectedImage by remember { mutableStateOf<ImageAssetWithLabels?>(null) }
    var selectedImageFeedback by remember { mutableStateOf<List<ConceptFeedback>>(emptyList()) }
    var relinkTargetId by remember { mutableStateOf<String?>(null) }
    var showStatistics by remember { mutableStateOf(false) }
    var recognitionUri by remember { mutableStateOf<Uri?>(null) }
    var showDatasetImagePicker by remember { mutableStateOf(false) }
    var recognitionResults by remember { mutableStateOf<List<ConceptMatch>>(emptyList()) }
    var recognitionLoading by remember { mutableStateOf(false) }
    var recognitionError by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<com.sf12.imagelearn.recognition.ImageSearchMatch>>(emptyList()) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchProgress by remember { mutableStateOf<com.sf12.imagelearn.recognition.IndexProgress?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedImageIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchAssignment by remember { mutableStateOf(false) }
    var showConceptManager by remember { mutableStateOf(false) }
    var showEvaluation by remember { mutableStateOf(false) }
    var evaluationLoading by remember { mutableStateOf(false) }
    var evaluationResults by remember { mutableStateOf<List<ConceptEvaluationResult>?>(null) }
    var evaluationError by remember { mutableStateOf<String?>(null) }
    var evaluationProgress by remember { mutableStateOf<com.sf12.imagelearn.recognition.IndexProgress?>(null) }

    val relinkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val imageId = relinkTargetId
        relinkTargetId = null
        if (uri != null && imageId != null) {
            status = "Verifying selected image…"
            scope.launch {
                val relinked = importer.relinkImage(imageId, uri)
                status = if (relinked) "Original image successfully reconnected."
                else "Relinking failed: the file could not be read or its SHA-256 did not match."
            }
        }
    }

    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { destination: Uri? ->
        if (destination != null) {
            status = "Exporting dataset and verifying original images…"
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) { exporter.export(destination) }
                    status = "Exported ${result.imageCount} images, ${result.conceptCount} concepts and ${result.labelCount} labels."
                } catch (error: Exception) {
                    status = "Export failed: ${error.message ?: "could not create dataset archive"}"
                }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { selected: List<Uri> ->
        if (selected.isNotEmpty()) {
            status = "Importing ${selected.size} image(s)…"
            scope.launch {
                val result = importer.importUris(selected)
                status = "Imported ${result.imported} · duplicates ${result.duplicates} · failed ${result.failed}"
            }
        }
    }

    val recognitionPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            recognitionUri = uri
            recognitionResults = emptyList()
            recognitionError = null
            recognitionLoading = true
            scope.launch {
                try {
                    try {
                        context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (_: Exception) {
                        // The current read grant is sufficient for this recognition session.
                    }
                    if (concepts.isEmpty()) {
                        recognitionError = "Create concepts first, then compare this image against them."
                    } else {
                        recognitionResults = recogniser.recognise(uri, concepts.map { it.name })
                        if (recognitionResults.isEmpty()) recognitionError = "No concept matches were returned."
                    }
                } catch (error: Exception) {
                    recognitionError = error.message ?: "The image could not be analysed."
                } finally {
                    recognitionLoading = false
                }
            }
        }
    }

    fun startConceptEvaluation() {
        showEvaluation = true
        evaluationLoading = true
        evaluationResults = null
        evaluationError = null
        evaluationProgress = null
        scope.launch {
            try {
                val feedback = withContext(Dispatchers.IO) { dao.getAllConceptFeedback() }
                evaluationResults = recogniser.evaluateConcepts(dao, images, concepts, feedback) { progress ->
                    evaluationProgress = progress
                }
            } catch (error: Exception) {
                evaluationError = error.message ?: "Evaluation failed."
            } finally {
                evaluationLoading = false
            }
        }
    }

    MaterialTheme(colorScheme = colorScheme) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text("ImageLearn", fontWeight = FontWeight.Bold)
                            Text("Visual recognition workspace", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Compare an image with your concepts", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            "Compare a picture against concepts you have created. Results are suggestions only and never change your dataset.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Search your gallery") },
                            placeholder = { Text("e.g. forest, Selena, insects") }
                        )
                        Button(
                            onClick = {
                                searchLoading = true
                                searchResults = emptyList()
                                searchProgress = null
                                scope.launch {
                                    try {
                                        searchResults = recogniser.searchGallery(searchQuery, dao, images) { progress ->
                                            searchProgress = progress
                                        }
                                    } catch (error: Exception) {
                                        status = "Search failed: ${error.message ?: "unknown error"}"
                                    } finally { searchLoading = false }
                                }
                            },
                            enabled = searchQuery.isNotBlank() && !searchLoading,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (searchLoading) "Indexing and searching…" else "Search gallery") }
                        if (searchLoading) {
                            LinearProgressIndicator(
                                progress = { searchProgress?.let { if (it.total == 0) 0f else it.completed.toFloat() / it.total } ?: 0f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                searchProgress?.let { "Indexing images: ${it.completed} / ${it.total}" } ?: "Preparing MobileCLIP2…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        OutlinedButton(
                            onClick = { showDatasetImagePicker = true },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Choose image from dataset") }
                        TextButton(
                            onClick = { recognitionPicker.launch(arrayOf("image/*")) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Choose image with Android file picker instead") }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Your dataset", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${images.size} images", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { picker.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1f)) { Text("Import images") }
                    OutlinedButton(onClick = { showNewConcept = true }, modifier = Modifier.weight(1f)) { Text("New concept") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { showStatistics = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Statistics") }
                    OutlinedButton(onClick = { startConceptEvaluation() }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Evaluate") }
                    OutlinedButton(onClick = { showConceptManager = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Concepts") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { selectionMode = !selectionMode; selectedImageIds = emptySet() }, modifier = Modifier.weight(1f)) {
                        Text(if (selectionMode) "Cancel selection" else "Select images")
                    }
                    Button(
                        onClick = { showBatchAssignment = true },
                        enabled = selectedImageIds.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) { Text("Assign concepts (${selectedImageIds.size})") }
                }
                OutlinedButton(onClick = { exportPicker.launch("ImageLearn-dataset.zip") }, modifier = Modifier.fillMaxWidth()) { Text("Backup ZIP") }

                val trainCount = images.count { it.image.datasetSplit == "TRAIN" }
                val validationCount = images.count { it.image.datasetSplit == "VALIDATION" }
                val testCount = images.count { it.image.datasetSplit == "TEST" }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SplitCount("Train", trainCount)
                    SplitCount("Validation", validationCount)
                    SplitCount("Test", testCount)
                    SplitCount("Concepts", concepts.size)
                }
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                if (searchResults.isNotEmpty()) {
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Search results", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = { searchResults = emptyList() }) { Text("Clear") }
                            }
                            LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(searchResults.take(50), key = { it.image.image.id }) { result ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        AsyncImage(
                                            model = Uri.parse(result.image.image.contentUri),
                                            contentDescription = result.image.image.displayName,
                                            modifier = Modifier.size(58.dp),
                                            contentScale = ContentScale.Crop
                                        )
                                        Text(result.image.image.displayName, modifier = Modifier.weight(1f), maxLines = 2, style = MaterialTheme.typography.bodySmall)
                                        Text("${result.similarityPercent}%", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                            Text("Similarity percentages are ranking indicators, not probabilities.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                if (images.isEmpty()) {
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Your dataset is empty", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("Import a collection of images and create concepts to begin building your own dataset.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    LazyColumn(Modifier.heightIn(min = 160.dp, max = 520.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
                        items(images, key = { it.image.id }) { item ->
                            ImageRow(
                                item = item,
                                onClick = {
                                    scope.launch {
                                        selectedImageFeedback = withContext(Dispatchers.IO) {
                                            dao.getConceptFeedbackForImage(item.image.id)
                                        }
                                        selectedImage = item
                                    }
                                },
                                onRelink = { relinkTargetId = item.image.id; relinkPicker.launch(arrayOf("image/*")) },
                                onSplitChange = { split -> scope.launch { withContext(Dispatchers.IO) { dao.updateDatasetSplit(item.image.id, split) } } },
                                selectionMode = selectionMode,
                                selected = item.image.id in selectedImageIds,
                                onSelectionChange = { checked ->
                                    selectedImageIds = if (checked) selectedImageIds + item.image.id else selectedImageIds - item.image.id
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDatasetImagePicker) {
        DatasetImagePickerDialog(
            images = images,
            onDismiss = { showDatasetImagePicker = false },
            onSelect = { item ->
                showDatasetImagePicker = false
                val uri = Uri.parse(item.image.contentUri)
                recognitionUri = uri
                recognitionResults = emptyList()
                recognitionError = null
                recognitionLoading = true
                scope.launch {
                    try {
                        // Always analyse the app-private preview for dataset selections.
                        // The original document URI may no longer have a provider grant.
                        val thumbnailStore = ThumbnailStore(context)
                        val cachedPreview = thumbnailStore.thumbnailFile(item.image.id)
                        if (!cachedPreview.isFile || cachedPreview.length() <= 0L) {
                            thumbnailStore.create(item.image.id, uri, replaceExisting = true)
                        }
                        check(cachedPreview.isFile && cachedPreview.length() > 0L) {
                            "This image has no readable cached preview. Reconnect the original image, then try again."
                        }
                        val previewUri = Uri.fromFile(cachedPreview)
                        recognitionUri = previewUri
                        if (concepts.isEmpty()) {
                            recognitionError = "Create concepts first, then compare this image against them."
                        } else {
                            recognitionResults = recogniser.recognise(previewUri, concepts.map { it.name })
                            if (recognitionResults.isEmpty()) recognitionError = "No concept matches were returned."
                        }
                    } catch (error: Exception) {
                        recognitionError = error.message ?: "The image could not be analysed."
                    } finally {
                        recognitionLoading = false
                    }
                }
            }
        )
    }

    if (recognitionUri != null) {
        RecognitionDialog(
            uri = recognitionUri!!,
            results = recognitionResults,
            loading = recognitionLoading,
            error = recognitionError,
            onDismiss = { recognitionUri = null },
            onChooseAnother = {
                recognitionUri = null
                recognitionPicker.launch(arrayOf("image/*"))
            }
        )
    }

    if (showStatistics) {
        DatasetStatisticsDialog(images = images, concepts = concepts, onDismiss = { showStatistics = false })
    }
    if (showEvaluation) {
        ConceptEvaluationDialog(
            results = evaluationResults,
            loading = evaluationLoading,
            error = evaluationError,
            progress = evaluationProgress,
            onRefresh = { startConceptEvaluation() },
            onDismiss = { showEvaluation = false }
        )
    }
    if (showConceptManager) {
        ConceptManagementDialog(
            concepts = concepts,
            onRename = { conceptId, newName ->
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { dao.renameConcept(conceptId, newName) }
                        status = "Concept renamed."
                    } catch (error: Exception) {
                        status = "Rename failed: ${error.message ?: "name may already exist"}"
                    }
                }
            },
            onDismiss = { showConceptManager = false }
        )
    }
    if (showBatchAssignment) {
        BatchConceptAssignmentDialog(
            selectedCount = selectedImageIds.size,
            concepts = concepts,
            onDismiss = { showBatchAssignment = false },
            onSave = { conceptIds ->
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val now = System.currentTimeMillis()
                            val refs = selectedImageIds.flatMap { imageId ->
                                conceptIds.map { conceptId -> ImageConceptCrossRef(imageId, conceptId, "MANUAL", "CONFIRMED", now) }
                            }
                            dao.replaceLabelsForImages(selectedImageIds.toList(), refs)
                        }
                        status = "Updated concepts for ${selectedImageIds.size} images."
                        selectedImageIds = emptySet()
                        selectionMode = false
                        showBatchAssignment = false
                    } catch (error: Exception) {
                        status = "Batch assignment failed: ${error.message}"
                    }
                }
            }
        )
    }

    if (showNewConcept) {
        val matchingConcepts = concepts.filter { concept ->
            conceptName.isNotBlank() && concept.name.contains(conceptName.trim(), ignoreCase = true)
        }.take(8)
        val exactConceptExists = concepts.any { it.name.equals(conceptName.trim(), ignoreCase = true) }
        AlertDialog(
            onDismissRequest = { showNewConcept = false },
            title = { Text("Create concept") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = conceptName,
                        onValueChange = { conceptName = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Search existing concepts or enter a new one") },
                        singleLine = true
                    )
                    if (conceptName.isNotBlank()) {
                        Text(
                            if (exactConceptExists) "This concept already exists."
                            else if (matchingConcepts.isNotEmpty()) "Similar existing concepts"
                            else "No matching concept found.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        matchingConcepts.forEach { match ->
                            TextButton(
                                onClick = { conceptName = match.name },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) { Text(match.name) }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = conceptName.trim()
                        if (name.isNotEmpty() && !exactConceptExists) scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    dao.insertConcept(Concept(UUID.randomUUID().toString(), name, System.currentTimeMillis()))
                                }
                                status = "Concept saved: " + name
                                conceptName = ""
                                showNewConcept = false
                            } catch (error: Exception) {
                                status = "Concept creation failed: ${error.message ?: "name may already exist"}"
                            }
                        }
                    },
                    enabled = conceptName.isNotBlank() && !exactConceptExists
                ) { Text("Save") }
            },
            dismissButton = { OutlinedButton(onClick = { showNewConcept = false }) { Text("Cancel") } }
        )
    }

    selectedImage?.let { image ->
        LabelEditor(
            image = image,
            concepts = concepts,
            feedback = selectedImageFeedback,
            onDismiss = { selectedImage = null },
            onSave = { positiveIds, negativeIds ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val now = System.currentTimeMillis()
                        dao.replaceLabels(image.image.id, positiveIds.map { id ->
                            ImageConceptCrossRef(image.image.id, id, "MANUAL", "CONFIRMED", now)
                        })
                        val annotations = (positiveIds.map { id ->
                            ConceptFeedback(image.image.id, id, true, now)
                        } + negativeIds.map { id ->
                            ConceptFeedback(image.image.id, id, false, now)
                        })
                        dao.replaceConceptFeedback(image.image.id, annotations)
                    }
                    selectedImage = null
                    selectedImageFeedback = emptyList()
                    status = "Concept annotations updated."
                }
            }
        )
    }
}

@Composable
private fun SplitCount(label: String, count: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(count.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


@Composable
private fun DatasetImagePickerDialog(
    images: List<ImageAssetWithLabels>,
    onDismiss: () -> Unit,
    onSelect: (ImageAssetWithLabels) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(images, query) {
        if (query.isBlank()) images
        else images.filter { it.image.displayName.contains(query.trim(), ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose an image from your dataset") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Find image by filename") }
                )
                if (images.isEmpty()) {
                    Text("Your dataset is empty. Import images first.")
                } else if (filtered.isEmpty()) {
                    Text("No dataset images match that filename.")
                } else {
                    Text("${filtered.size} image(s)", style = MaterialTheme.typography.labelSmall)
                    LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(filtered, key = { it.image.id }) { item ->
                            val context = LocalContext.current
                            val preview = remember(item.image.id, item.image.contentUri) {
                                File(context.filesDir, "imagelearn/thumbnails/${item.image.id}.jpg")
                                    .takeIf { it.isFile && it.length() > 0L }
                                    ?: Uri.parse(item.image.contentUri)
                            }
                            Card(onClick = { onSelect(item) }) {
                                Row(
                                    Modifier.fillMaxWidth().padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AsyncImage(
                                        model = preview,
                                        contentDescription = item.image.displayName,
                                        modifier = Modifier.size(56.dp),
                                        contentScale = ContentScale.Crop
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(item.image.displayName, fontWeight = FontWeight.Medium, maxLines = 2)
                                        Text(item.labels.joinToString(" · ") { it.name }.ifBlank { "No concepts assigned" },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2)
                                    }
                                    Text("Select", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun RecognitionDialog(
    uri: Uri,
    results: List<ConceptMatch>,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onChooseAnother: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Concept matches", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("MobileCLIP2 · your saved concepts", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                AsyncImage(
                    model = uri,
                    contentDescription = "Image being analysed",
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    contentScale = ContentScale.Fit
                )
                if (loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Analysing image…", style = MaterialTheme.typography.bodyMedium)
                } else if (error != null) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("${results.size} ranked concept matches · similarity %", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(results, key = { it.concept }) { suggestion ->
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(suggestion.concept, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                    Text("${(((suggestion.similarity + 1f) / 2f) * 100f).toInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                                LinearProgressIndicator(
                                    progress = { ((suggestion.similarity + 1f) / 2f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
                Text(
                    "Similarity percentages are ranking indicators, not probabilities. Nothing is saved or labelled automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onChooseAnother, modifier = Modifier.fillMaxWidth()) { Text("Choose another image") }
            }
        }
    }
}

@Composable
private fun ImageRow(
    item: ImageAssetWithLabels,
    onClick: () -> Unit,
    onRelink: () -> Unit,
    onSplitChange: (String) -> Unit,
    selectionMode: Boolean,
    selected: Boolean,
    onSelectionChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val preview = remember(item.image.id, item.image.contentUri) {
        File(context.filesDir, "imagelearn/thumbnails/${item.image.id}.jpg")
            .takeIf { it.isFile && it.length() > 0L }
            ?: Uri.parse(item.image.contentUri)
    }
    Card(onClick = { if (selectionMode) onSelectionChange(!selected) else onClick() }, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selectionMode) Checkbox(checked = selected, onCheckedChange = onSelectionChange)
            AsyncImage(model = preview, contentDescription = item.image.displayName, modifier = Modifier.size(92.dp), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(item.image.displayName, fontWeight = FontWeight.SemiBold, maxLines = 2)
                val dimensions = if (item.image.width != null && item.image.height != null) "${item.image.width} × ${item.image.height}" else item.image.mimeType
                Text(dimensions, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (item.labels.isEmpty()) "No concepts assigned" else item.labels.joinToString(" · ") { it.name }, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                Text("Split: " + item.image.datasetSplit.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                var splitMenuExpanded by remember(item.image.id) { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { splitMenuExpanded = true }, contentPadding = PaddingValues(0.dp)) { Text("Change split") }
                    DropdownMenu(expanded = splitMenuExpanded, onDismissRequest = { splitMenuExpanded = false }) {
                        listOf("TRAIN", "VALIDATION", "TEST").forEach { split ->
                            DropdownMenuItem(text = { Text(split.lowercase().replaceFirstChar { it.uppercase() }) }, onClick = { splitMenuExpanded = false; onSplitChange(split) })
                        }
                    }
                }
                Text("Tap card to edit labels", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!selectionMode) TextButton(onClick = onRelink, contentPadding = PaddingValues(0.dp)) { Text("Reconnect original") }
            }
        }
    }
}

@Composable
private fun LabelEditor(
    image: ImageAssetWithLabels,
    concepts: List<Concept>,
    feedback: List<ConceptFeedback>,
    onDismiss: () -> Unit,
    onSave: (Set<String>, Set<String>) -> Unit
) {
    val states = remember(image.image.id, concepts, feedback) {
        mutableStateMapOf<String, String>().apply {
            val recorded = feedback.associate { it.conceptId to it.isPositive }
            concepts.forEach { concept ->
                this[concept.id] = when (recorded[concept.id]) {
                    true -> "PRESENT"
                    false -> "ABSENT"
                    null -> if (image.labels.any { it.id == concept.id }) "PRESENT" else "UNMARKED"
                }
            }
        }
    }
    var query by remember(image.image.id) { mutableStateOf("") }
    var expandedConceptId by remember(image.image.id) { mutableStateOf<String?>(null) }
    val filteredConcepts = remember(concepts, query) {
        if (query.isBlank()) concepts
        else concepts.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Concepts for " + image.image.displayName) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Search concepts") }
                )
                Text("Present = positive example · Not present = negative example · Unmarked = ignored", style = MaterialTheme.typography.labelSmall)
                if (filteredConcepts.isEmpty()) {
                    Text("No concepts match that search.")
                } else {
                    LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(filteredConcepts, key = { it.id }) { concept ->
                            val state = states[concept.id] ?: "UNMARKED"
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(concept.name, modifier = Modifier.weight(1f), maxLines = 2)
                                Box {
                                    TextButton(onClick = { expandedConceptId = concept.id }) {
                                        Text(
                                            when (state) {
                                                "PRESENT" -> "Present"
                                                "ABSENT" -> "Not present"
                                                else -> "Unmarked"
                                            }
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = expandedConceptId == concept.id,
                                        onDismissRequest = { expandedConceptId = null }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Present") },
                                            onClick = { states[concept.id] = "PRESENT"; expandedConceptId = null }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Not present") },
                                            onClick = { states[concept.id] = "ABSENT"; expandedConceptId = null }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Unmarked") },
                                            onClick = { states[concept.id] = "UNMARKED"; expandedConceptId = null }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val positive = states.filterValues { it == "PRESENT" }.keys.toSet()
                val negative = states.filterValues { it == "ABSENT" }.keys.toSet()
                onSave(positive, negative)
            }) { Text("Save annotations") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } }
    )
}


@Composable
private fun ConceptManagementDialog(
    concepts: List<Concept>,
    onRename: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var editing by remember { mutableStateOf<Concept?>(null) }
    var name by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    val filteredConcepts = remember(concepts, query) {
        if (query.isBlank()) concepts
        else concepts.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage concepts") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Search concepts") }
                )
                Text("${filteredConcepts.size} of ${concepts.size} concepts", style = MaterialTheme.typography.labelSmall)
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(filteredConcepts, key = { it.id }) { concept ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(concept.name, modifier = Modifier.weight(1f))
                            TextButton(onClick = { editing = concept; name = concept.name }) { Text("Rename") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
    if (editing != null) {
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Rename concept") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("New name") }) },
            confirmButton = {
                Button(onClick = {
                    val value = name.trim()
                    if (value.isNotEmpty()) {
                        onRename(editing!!.id, value)
                        editing = null
                    }
                }, enabled = name.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun BatchConceptAssignmentDialog(
    selectedCount: Int,
    concepts: List<Concept>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    val selected = remember { mutableStateOf<Set<String>>(emptySet()) }
    var query by remember { mutableStateOf("") }
    val filteredConcepts = remember(concepts, query) {
        if (query.isBlank()) concepts
        else concepts.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assign concepts") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Apply the selected concepts to $selectedCount images. Existing assignments on those images will be replaced.")
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Search concepts") }
                )
                if (concepts.isEmpty()) Text("Create a concept first.")
                else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(filteredConcepts, key = { it.id }) { concept ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = concept.id in selected.value, onCheckedChange = { checked ->
                                selected.value = if (checked) selected.value + concept.id else selected.value - concept.id
                            })
                            Text(concept.name)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(selected.value) }, enabled = selected.value.isNotEmpty()) { Text("Apply to images") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun DatasetStatisticsDialog(images: List<ImageAssetWithLabels>, concepts: List<Concept>, onDismiss: () -> Unit) {
    val trainCount = images.count { it.image.datasetSplit == "TRAIN" }
    val validationCount = images.count { it.image.datasetSplit == "VALIDATION" }
    val testCount = images.count { it.image.datasetSplit == "TEST" }
    val unlabelledCount = images.count { it.labels.isEmpty() }
    val labelledCount = images.size - unlabelledCount
    val conceptCounts = concepts.map { concept -> concept to images.filter { image -> image.labels.any { it.id == concept.id } } }.sortedBy { it.second.size }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dataset statistics") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text("Images: ${images.size}", fontWeight = FontWeight.SemiBold)
                    Text("Labelled: $labelledCount · Unlabelled: $unlabelledCount")
                    Text("Training: $trainCount · Validation: $validationCount · Test: $testCount")
                    Text("Concepts: ${concepts.size}")
                }
                item {
                    Text("Images per concept", fontWeight = FontWeight.SemiBold)
                    Text("Counts include each image once per concept. An image may contribute to several concepts.")
                }
                items(conceptCounts, key = { it.first.id }) { (concept, count) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(concept.name, maxLines = 1, modifier = Modifier.weight(1f))
                            Text(count.size.toString(), fontWeight = FontWeight.SemiBold)
                        }
                        LinearProgressIndicator(progress = { if (images.isEmpty()) 0f else count.size.toFloat() / images.size.toFloat() }, modifier = Modifier.fillMaxWidth())
                        val trainExamples = count.count { it.image.datasetSplit == "TRAIN" }
                        val validationExamples = count.count { it.image.datasetSplit == "VALIDATION" }
                        val testExamples = count.count { it.image.datasetSplit == "TEST" }
                        Text("Train $trainExamples · Validation $validationExamples · Test $testExamples", style = MaterialTheme.typography.labelSmall)
                        if (count.isEmpty()) Text("No labelled examples", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                        else if (count.size < 10) Text("Very small sample — collect more examples before training.", style = MaterialTheme.typography.labelSmall)
                    }
                }
                item {
                    val nonZero = conceptCounts.map { it.second.size }.filter { it > 0 }
                    if (nonZero.isNotEmpty()) {
                        val ratio = nonZero.maxOrNull()!!.toFloat() / nonZero.minOrNull()!!.toFloat()
                        Text(if (ratio >= 5f) "Large class imbalance: largest concept has ${String.format("%.1f", ratio)}× as many examples as the smallest non-empty concept." else "Largest-to-smallest non-empty concept ratio: ${String.format("%.1f", ratio)}×.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                item {
                    Text("These are dataset counts, not a measure of model quality. Training readiness also depends on label accuracy, diversity and split coverage.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun ConceptEvaluationDialog(
    results: List<ConceptEvaluationResult>?,
    loading: Boolean,
    error: String?,
    progress: com.sf12.imagelearn.recognition.IndexProgress?,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.88f).padding(16.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Concept evaluation", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("MobileCLIP2 · validation-calibrated · held-out test", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                Text(
                    "Thresholds are selected using Validation examples only. Precision, recall and F1 are measured on Test examples. Unmarked pairs are excluded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (loading) {
                    LinearProgressIndicator(
                        progress = { progress?.let { if (it.total == 0) 0f else it.completed.toFloat() / it.total } ?: 0f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        progress?.let { "Preparing labelled image embeddings: ${it.completed} / ${it.total}" }
                            ?: "Preparing MobileCLIP2 evaluation…",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (error != null) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                if (!loading && results.isNullOrEmpty() && error == null) {
                    Text("No evaluation results yet. Mark examples as Present or Not present in the image editor.")
                }
                if (!results.isNullOrEmpty()) {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(results, key = { it.concept }) { result ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(result.concept, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Validation: +${result.validationPositive} / -${result.validationNegative}   ·   Test: +${result.testPositive} / -${result.testNegative}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (result.f1 != null && result.precision != null && result.recall != null) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Precision ${(result.precision * 100f).toInt()}%")
                                            Text("Recall ${(result.recall * 100f).toInt()}%")
                                            Text("F1 ${(result.f1 * 100f).toInt()}%", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                        Text(
                                            "TP ${result.truePositive} · FP ${result.falsePositive} · FN ${result.falseNegative} · TN ${result.trueNegative} · Threshold ${String.format("%.3f", result.threshold)}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    } else {
                                        Text(result.message ?: "Not enough annotated examples.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
                OutlinedButton(onClick = onRefresh, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                    Text(if (loading) "Evaluating…" else "Run evaluation")
                }
            }
        }
    }
}
