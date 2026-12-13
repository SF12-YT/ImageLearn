# ImageLearn — Architecture

## 1. Goals

ImageLearn is a model-development environment for multi-label visual recognition. It must support both concept-level image-text matching and user-customised recognition.

The architecture separates:

1. Dataset and asset management.
2. Recognition/inference.
3. Training and model versioning.
4. Evaluation.
5. Model packaging and external integration.

The gallery/search application is a separate consumer, not a required runtime dependency of ImageLearn.

## 2. Logical components

### Dataset manager
- Imports image files and collections.
- Records stable image IDs, content hashes, dimensions, MIME type and storage location.
- Maintains reusable concepts and image-to-concept associations.
- Records label provenance: manual, imported ground truth, model suggestion, or user-confirmed suggestion.
- Tracks dataset membership and split assignment.

### Recognition adapter
A common interface hides model-specific implementation details. Adapters expose preprocessing metadata, image embedding extraction, text embedding extraction where supported, and prediction operations.

### Training engine
Starts with a frozen pretrained image encoder and trains a small multi-label classifier on extracted embeddings. Later stages may support parameter-efficient or full encoder fine-tuning.

### Evaluation engine
Evaluates a specific immutable model version against a labelled evaluation dataset. It reports per-concept and aggregate metrics, threshold configuration, and errors.

### Model registry and exporter
Stores model versions and their provenance. Exports weights, architecture/configuration, vocabulary, preprocessing, runtime requirements and embedding compatibility metadata.

## 3. Initial data flow

1. User imports images.
2. Importer validates files, computes hashes and registers assets.
3. User assigns labels, or an available recognition adapter suggests candidates.
4. Suggestions remain unconfirmed until accepted or corrected.
5. A dataset split is assigned and protected from accidental cross-split duplication.
6. Training consumes only eligible training records.
7. Validation data may be used for model selection and threshold calibration.
8. Test data is reserved for final independent evaluation.
9. A model version is registered and optionally exported.

## 4. Model strategy

Initial candidate: a pretrained CLIP-style vision-language encoder, with MobileCLIP-family models evaluated for mobile suitability. Other candidates, including SigLIP-family models, may be benchmarked through the same adapter.

Do not assume that every model supports the same image sizes, tokenizer, embedding dimensions, operators or mobile runtime. These are explicit adapter/package properties.

Initial custom training:
- Freeze the pretrained encoder.
- Extract and cache image embeddings.
- Train a multi-label classifier using binary cross-entropy with logits.
- Use validation data for threshold calibration and model selection.
- Preserve a replay sample or retraining dataset to reduce catastrophic forgetting.

Later:
- Parameter-efficient fine-tuning.
- Encoder fine-tuning.
- Open-vocabulary detection and segmentation as separate capabilities.

## 5. Semantic search

The separate gallery application computes image embeddings using a specific encoder version and compares them with text embeddings from the compatible text encoder. Similarity scores are ranking signals, not calibrated probabilities.

Every embedding index records the encoder/model compatibility identifier. An incompatible encoder change requires re-embedding the gallery. A classifier-head-only update does not necessarily invalidate image embeddings.

For multi-concept queries, the search layer should support explicit combination strategies (for example, weighted score aggregation or filtering). The strategy must be documented and evaluated rather than assumed.

## 6. Storage

- SQLite: metadata, concepts, labels, datasets, runs, evaluations and model registry.
- Filesystem: original images, thumbnails, embedding files and model artifacts.
- Original files are immutable from ImageLearn's perspective.
- Derived assets can be regenerated from originals and recorded preprocessing/model versions.

## 7. Security and reliability

- Treat imported images and model packages as untrusted input.
- Validate file type, dimensions and package paths before processing.
- Do not execute code from imported model packages.
- Keep model loading restricted to supported formats and runtimes.
- Use transactions for metadata changes and atomic writes for artifacts.
- Preserve dataset split provenance and model lineage.

## 8. Platform direction

Keep ML/training logic in Python initially. Evaluate Android as an import/review/inference client and later as a standalone inference target. ONNX Runtime is the initial portability candidate; LiteRT remains an alternative if conversion and device benchmarks justify it.
