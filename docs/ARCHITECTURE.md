# ImageLearn — Architecture

## 1. Goals

ImageLearn is an Android-native model-development environment for multi-label visual recognition. It supports dataset creation, concept labelling, model customisation, evaluation and portable model export.

ImageLearn and the eventual gallery/search application are separate Android apps. The gallery consumes exported model packages; it does not depend on ImageLearn being installed.

## 2. Android application layers

### Presentation
- Kotlin UI built with Jetpack Compose.
- Screens for image collections, concept management, suggestion review, training, evaluation and model exports.
- Long-running imports/indexing/inference must be cancellable and report progress.

### Dataset and asset layer
- Android Storage Access Framework / document picker for user-selected images.
- Stable internal image IDs and SHA-256 content hashes.
- Store source content URIs and persist read grants where supported; do not silently copy the user's whole gallery.
- Room/SQLite stores image metadata, concepts, image-label relationships and later dataset membership.
- App-private storage will hold generated thumbnails, embeddings and model files.

### Recognition layer
A Kotlin-facing model interface hides runtime-specific details. Adapters expose preprocessing metadata, image embedding extraction, text embedding extraction where supported, and prediction operations.

### Training/customisation
Training must respect Android memory, thermal, battery, storage and accelerator constraints. First investigate training a small classifier over frozen pretrained embeddings. Do not assume full encoder fine-tuning is viable on a phone.

### Evaluation
Evaluate an immutable model version against a labelled evaluation dataset. Report per-concept and aggregate metrics, thresholds and errors.

### Model registry and exporter
Store model versions and provenance. Export weights, architecture/configuration, vocabulary, preprocessing, runtime requirements and embedding compatibility metadata.

## 3. Current dataset flow

1. User selects images through Android's system document picker.
2. Importer checks MIME type and decodable dimensions, computes SHA-256 and skips duplicate content.
3. Metadata and source content URI are saved in Room.
4. User creates reusable concepts.
5. User assigns any number of independent concepts to each image.
6. Manual labels are recorded with MANUAL source and CONFIRMED review status.
7. Future model suggestions will have separate provenance and review states; they must never silently become ground truth.

## 4. Initial model strategy

Evaluate pretrained mobile-capable vision-language encoders through a common adapter. MobileCLIP-family models are candidates, not a locked choice. Benchmark Android runtime compatibility, model size, memory, latency, battery/thermal impact, licence and output quality before selecting one.

Initial customisation candidate:
- Run a frozen pretrained image encoder on-device.
- Cache image embeddings.
- Train a small multi-label classifier over embeddings if a practical Android training path exists.
- Use validation data for threshold calibration and model selection.

If on-device training proves impractical, investigate a clearly documented model-build workflow that still produces packages consumed entirely by Android apps. No desktop product is planned.

## 5. Semantic search

The separate Android gallery computes image embeddings using a specific encoder version and compares them with compatible text embeddings. Similarity scores are ranking signals, not calibrated probabilities.

Every embedding index records its encoder compatibility identifier. An incompatible encoder change requires re-embedding the gallery. A classifier-head-only update does not necessarily invalidate image embeddings.

## 6. Storage

- Room/SQLite: image metadata, concepts, labels, datasets, runs and evaluations.
- Android content URIs: references to selected originals; persisted grants where supported.
- App-private files: thumbnails, embedding files, model artifacts and temporary processing data.
- Original images are not overwritten.
- Derived assets can be regenerated when source content remains accessible.
- Future UI must explain when a source URI is unavailable and provide a relink workflow.

## 7. Runtime and reliability

Benchmark LiteRT and ONNX Runtime Mobile against representative models. Choose based on operator support, conversion fidelity, hardware acceleration, app size, latency, memory and maintenance.

- Treat imported images and model packages as untrusted input.
- Validate image MIME type and dimensions; enforce configurable limits.
- Do not execute code from imported model packages.
- Use transactions for metadata changes and atomic writes for artifacts.
- Respect Android lifecycle and background-work restrictions.
- Preserve dataset split provenance and model lineage.

## 8. Platform boundary

The product is Android-only. Kotlin is the application language and Android is the deployment platform for ImageLearn and the planned gallery. External tooling is an implementation aid, not a desktop product requirement.
