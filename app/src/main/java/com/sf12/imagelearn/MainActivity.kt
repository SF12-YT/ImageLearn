package com.sf12.imagelearn

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.sf12.imagelearn.data.*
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
    val dao = remember { ImageLearnDatabase.get(context).dao() }
    val importer = remember { ImageImportRepository(context, dao) }
    val exporter = remember { DatasetExportRepository(context, dao) }
    val images by dao.observeImages().collectAsState(initial = emptyList())
    val concepts by dao.observeConcepts().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("Import images to begin building your dataset.") }
    var showNewConcept by remember { mutableStateOf(false) }
    var conceptName by remember { mutableStateOf("") }
    var selectedImage by remember { mutableStateOf<ImageAssetWithLabels?>(null) }
    var relinkTargetId by remember { mutableStateOf<String?>(null) }
    var showStatistics by remember { mutableStateOf(false) }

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
            status = "Importing " + selected.size + " image(s)…"
            scope.launch {
                val result = importer.importUris(selected)
                status = "Imported " + result.imported + " · duplicates " + result.duplicates + " · failed " + result.failed
            }
        }
    }

    MaterialTheme {
        Scaffold(topBar = { TopAppBar(title = { Text("ImageLearn") }) }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { picker.launch(arrayOf("image/*")) }) { Text("Import images") }
                    OutlinedButton(onClick = { showNewConcept = true }) { Text("New concept") }
                    OutlinedButton(onClick = { showStatistics = true }) { Text("Statistics") }
                }
                OutlinedButton(onClick = { exportPicker.launch("ImageLearn-dataset.zip") }) { Text("Export dataset backup (.zip)") }
                Text(status, style = MaterialTheme.typography.bodySmall)
                Text(images.size.toString() + " images · " + concepts.size + " concepts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val trainCount = images.count { it.image.datasetSplit == "TRAIN" }
                val validationCount = images.count { it.image.datasetSplit == "VALIDATION" }
                val testCount = images.count { it.image.datasetSplit == "TEST" }
                Text("Train $trainCount · Validation $validationCount · Test $testCount", style = MaterialTheme.typography.bodySmall)
                if (images.isEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text("Your dataset is empty. Import a few images to get started.")
                } else {
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(images, key = { it.image.id }) { item ->
                            ImageRow(item, onClick = { selectedImage = item }, onRelink = { relinkTargetId = item.image.id; relinkPicker.launch(arrayOf("image/*")) }, onSplitChange = { split -> scope.launch { withContext(Dispatchers.IO) { dao.updateDatasetSplit(item.image.id, split) } } })
                        }
                    }
                }
            }
        }
    }

    if (showStatistics) {
        DatasetStatisticsDialog(
            images = images,
            concepts = concepts,
            onDismiss = { showStatistics = false }
        )
    }

    if (showNewConcept) {
        AlertDialog(
            onDismissRequest = { showNewConcept = false },
            title = { Text("Create concept") },
            text = {
                OutlinedTextField(
                    value = conceptName,
                    onValueChange = { conceptName = it },
                    label = { Text("Concept name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val name = conceptName.trim()
                    if (name.isNotEmpty()) scope.launch {
                        withContext(Dispatchers.IO) {
                            if (concepts.none { it.name.equals(name, ignoreCase = true) }) {
                                dao.insertConcept(Concept(UUID.randomUUID().toString(), name, System.currentTimeMillis()))
                            }
                        }
                        status = "Concept saved: " + name
                        conceptName = ""
                        showNewConcept = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { OutlinedButton(onClick = { showNewConcept = false }) { Text("Cancel") } }
        )
    }

    selectedImage?.let { image ->
        LabelEditor(
            image = image,
            concepts = concepts,
            onDismiss = { selectedImage = null },
            onSave = { ids ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val now = System.currentTimeMillis()
                        dao.replaceLabels(image.image.id, ids.map { id ->
                            ImageConceptCrossRef(image.image.id, id, "MANUAL", "CONFIRMED", now)
                        })
                    }
                    selectedImage = null
                    status = "Labels updated."
                }
            }
        )
    }
}

@Composable
private fun ImageRow(item: ImageAssetWithLabels, onClick: () -> Unit, onRelink: () -> Unit, onSplitChange: (String) -> Unit) {
    val context = LocalContext.current
    val preview = remember(item.image.id, item.image.contentUri) {
        File(context.filesDir, "imagelearn/thumbnails/${item.image.id}.jpg")
            .takeIf { it.isFile && it.length() > 0L }
            ?: Uri.parse(item.image.contentUri)
    }
    Card(onClick = onClick, shape = RoundedCornerShape(14.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = preview,
                contentDescription = item.image.displayName,
                modifier = Modifier.size(92.dp),
                contentScale = ContentScale.Crop
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.image.displayName, fontWeight = FontWeight.SemiBold, maxLines = 2)
                val dimensions = if (item.image.width != null && item.image.height != null) {
                    item.image.width.toString() + " × " + item.image.height
                } else item.image.mimeType
                Text(dimensions, style = MaterialTheme.typography.bodySmall)
                Text(
                    if (item.labels.isEmpty()) "No concepts assigned" else item.labels.joinToString(" · ") { it.name },
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Split: " + item.image.datasetSplit.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall)
                var splitMenuExpanded by remember(item.image.id) { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { splitMenuExpanded = true }, contentPadding = PaddingValues(0.dp)) { Text("Change split") }
                    DropdownMenu(expanded = splitMenuExpanded, onDismissRequest = { splitMenuExpanded = false }) {
                        listOf("TRAIN", "VALIDATION", "TEST").forEach { split ->
                            DropdownMenuItem(
                                text = { Text(split.lowercase().replaceFirstChar { it.uppercase() }) },
                                onClick = { splitMenuExpanded = false; onSplitChange(split) }
                            )
                        }
                    }
                }
                Text("Tap to edit labels", style = MaterialTheme.typography.labelSmall)
                TextButton(onClick = onRelink, contentPadding = PaddingValues(0.dp)) { Text("Reconnect original image") }
            }
        }
    }
}

@Composable
private fun LabelEditor(
    image: ImageAssetWithLabels,
    concepts: List<Concept>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    val selected = remember(image.image.id) { mutableStateOf(image.labels.map { it.id }.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Concepts for " + image.image.displayName) },
        text = {
            if (concepts.isEmpty()) Text("Create concepts first, then assign them to images.")
            else LazyColumn {
                items(concepts, key = { it.id }) { concept ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = concept.id in selected.value,
                            onCheckedChange = { checked ->
                                selected.value = if (checked) selected.value + concept.id else selected.value - concept.id
                            }
                        )
                        Text(concept.name)
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(selected.value) }) { Text("Save labels") } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } }
    )
}


@Composable
private fun DatasetStatisticsDialog(
    images: List<ImageAssetWithLabels>,
    concepts: List<Concept>,
    onDismiss: () -> Unit
) {
    val trainCount = images.count { it.image.datasetSplit == "TRAIN" }
    val validationCount = images.count { it.image.datasetSplit == "VALIDATION" }
    val testCount = images.count { it.image.datasetSplit == "TEST" }
    val unlabelledCount = images.count { it.labels.isEmpty() }
    val labelledCount = images.size - unlabelledCount
    val conceptCounts = concepts.map { concept ->
        concept to images.filter { image -> image.labels.any { it.id == concept.id } }
    }.sortedBy { it.second.size }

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
                        LinearProgressIndicator(
                            progress = { if (images.isEmpty()) 0f else count.size.toFloat() / images.size.toFloat() },
                            modifier = Modifier.fillMaxWidth()
                        )
                        val trainExamples = count.count { it.image.datasetSplit == "TRAIN" }
                        val validationExamples = count.count { it.image.datasetSplit == "VALIDATION" }
                        val testExamples = count.count { it.image.datasetSplit == "TEST" }
                        Text("Train $trainExamples · Validation $validationExamples · Test $testExamples", style = MaterialTheme.typography.labelSmall)
                        if (count.isEmpty()) {
                            Text("No labelled examples", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                        } else if (count.size < 10) {
                            Text("Very small sample — collect more examples before training.", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (conceptCounts.size >= 2) {
                    item {
                        val nonZero = conceptCounts.map { it.second.size }.filter { it > 0 }
                        if (nonZero.isNotEmpty()) {
                            val maxCount = nonZero.maxOrNull() ?: 0
                            val minCount = nonZero.minOrNull() ?: 0
                            val ratio = if (minCount == 0) null else maxCount.toFloat() / minCount.toFloat()
                            Text(
                                if (ratio == null) "Some concepts have no examples."
                                else if (ratio >= 5f) "Large class imbalance: the most frequent concept has ${String.format("%.1f", ratio)}× as many examples as the least frequent non-empty concept."
                                else "Largest-to-smallest non-empty concept ratio: ${String.format("%.1f", ratio)}×.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                item {
                    Text(
                        "These are dataset counts, not a measure of model quality. Training readiness also depends on label accuracy, diversity and split coverage.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
