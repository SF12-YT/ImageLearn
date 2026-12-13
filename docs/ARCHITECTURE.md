# ImageLearn — Architecture

## 1. Goals

ImageLearn is an Android-native model-development environment for multi-label visual recognition. It must support concept-level image-text matching, user-customised recognition, evaluation and portable model export.

The ImageLearn application and the eventual gallery/search application are separate Android apps. The gallery consumes exported model packages; it does not depend on ImageLearn being installed.

## 2. Android application layers

### Presentation layer
- Kotlin Android UI for image collections, concept management, review queues, training, evaluation and model exports.
- Use lifecycle-aware background work for imports, indexing and inference.
- Keep long-running work cancellable and report progress.

### Dataset and asset layer
- Imports images through Android's Storage Access Framework and Photo Picker where appropriate.
- Records stable image IDs, content hashes, dimensions, MIME type and source URI metadata.
- Maintains reusable concepts and image-to-concept associations.
- Records label provenance: manual, imported ground truth, model suggestion, or user-confirmed suggestion.
- Tracks dataset membership and split assignment.
- Uses Room/SQLite for metadata and app-private storage for generated assets.

### Recognition layer
A common Kotlin-facing model interface hides runtime-specific details. Model adapters expose preprocessing metadata, image embedding extraction, text embedding extraction where supported, and prediction operations.

### Training/customisation layer
Training must be designed around Android device constraints: memory, thermal behaviour, battery, storage, background execution and available accelerators. First investigate whether customisation can be performed efficiently on-device by training a small classifier over frozen pretrained embeddings. Do not assume full encoder fine-tuning is viable on a phone.

### Evaluation layer
Evaluates a specific immutable model version against a labelled evaluation dataset. It reports per-concept and aggregate metrics, threshold configuration and errors.

### Model registry and exporter
Stores model versions and provenance. Exports weights, architecture/configuration, vocabulary, preprocessing, runtime requirements and embedding compatibility metadata.

## 3. Initial data flow

1. User imports images from Android storage.
2. Importer validates files, computes hashes and registers assets.
3. User assigns labels, or an available on-device recognition adapter suggests candidates.
4. Suggestions remain unconfirmed until accepted or corrected.
5. A dataset split is assigned and protected from accidental cross-split duplication.
6. Training/customisation consumes only eligible training records.
7. Validation data may be used for model selection and threshold calibration.
8. Test data is reserved for final independent evaluation.
9. A model version is registered and optionally exported to a package usable by another Android app.

## 4. Model strategy

Evaluate pretrained mobile-capable vision-language encoders through a common adapter. MobileCLIP-family models are candidates, not a locked choice. Benchmark actual Android runtime compatibility, model size, memory use, latency, battery/thermal impact, licence and output quality before selecting one.

Do not assume that every model supports the same image sizes, tokenizer, embedding dimensions, operators or mobile runtime. These are explicit adapter/package properties.

Initial customisation candidate:
- Run a frozen pretrained image encoder on-device.
- Cache image embeddings.
- Train a small multi-label classifier over those embeddings if a practical Android training path is available.
- Use validation data for threshold calibration and model selection.
- Preserve training provenance and support repeatable retraining.

If on-device training proves impractical, investigate a clearly documented model-build workflow that still produces packages consumed entirely by Android apps. Do not introduce a desktop application as a product requirement.

Later possibilities:
- Parameter-efficient or full encoder fine-tuning, only if device feasibility is demonstrated.
- Open-vocabulary object detection and segmentation as separate capabilities.

## 5. Semantic search

The separate Android gallery application computes image embeddings using a specific encoder version and compares them with text embeddings from the compatible text encoder. Similarity scores are ranking signals, not calibrated probabilities.

Every embedding index records the encoder/model compatibility identifier. An incompatible encoder change requires re-embedding the gallery. A classifier-head-only update does not necessarily invalidate image embeddings.

For multi-concept queries, the search layer should support explicit combination strategies (for example, weighted score aggregation or filtering). The strategy must be documented and evaluated rather than assumed.

## 6. Android storage

- Room/SQLite: metadata, concepts, labels, datasets, runs and evaluations.
- App-private files: thumbnails, embedding files, model artifacts and temporary processing data.
- Android content URIs: references to user-selected originals; persist URI permissions when supported and needed.
- Do not silently duplicate an entire user gallery into app storage.
- Derived assets can be regenerated from accessible originals and recorded preprocessing/model versions.
- Provide clear handling when a source URI is moved, revoked or becomes unavailable.

## 7. Runtime and reliability

Benchmark LiteRT and ONNX Runtime Mobile against representative candidate models. Choose based on supported operators, model conversion fidelity, hardware acceleration, app size, latency, memory and maintenance.

- Treat imported images and model packages as untrusted input.
- Validate file type, dimensions and package paths before processing.
- Do not execute code from imported model packages.
- Use transactions for metadata changes and atomic writes for artifacts.
- Respect Android lifecycle and background-work restrictions.
- Preserve dataset split provenance and model lineage.

## 8. Product boundary

The product is Android-only. Kotlin is the application language and Android is the deployment platform for both ImageLearn and the planned gallery. Any external development tooling is an implementation aid, not a desktop application requirement.
