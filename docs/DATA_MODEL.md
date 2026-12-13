# ImageLearn — Initial Data Model

This document defines the logical schema. Exact SQL types and migrations will be added during Milestone 1.

## Entities

### images
One record per unique imported image asset.
- id: stable internal identifier.
- content_hash: cryptographic hash used for duplicate detection.
- original_path: managed path to the preserved original.
- original_filename: source filename for display only.
- mime_type, width, height, file_size.
- imported_at, optional source metadata.

A filename is never used as recognition ground truth.

### concepts
Reusable vocabulary entries.
- id: stable concept identifier.
- canonical_name: preferred display/search name.
- description: optional short disambiguation, not an image caption.
- created_at, updated_at, active.

### concept_aliases
Alternative terms mapped to one concept.
- id, concept_id, alias, locale (optional).

Aliases support search and vocabulary management; they do not automatically imply that all terms are visually interchangeable.

### image_labels
Many-to-many relationship between images and concepts.
- image_id, concept_id.
- status: confirmed, rejected, or pending review.
- source: manual, imported_ground_truth, model_suggestion, user_confirmed.
- source_model_version (nullable).
- confidence/similarity score (nullable).
- created_at, reviewed_at.

Only eligible confirmed labels may be used as training targets. Rejected suggestions are useful evaluation/feedback records, not positive labels.

### datasets
Named collections with a purpose:
- id, name.
- split: train, validation, test, or inference_only.
- created_at, description.

### dataset_members
- dataset_id, image_id.
- membership metadata and optional grouping key.

An image must not cross train/validation/test partitions. Duplicate and near-duplicate detection should be considered before split assignment.

### models
Immutable model-version registry:
- id, name, version.
- architecture, encoder identifier, embedding dimension.
- artifact path, package format.
- created_at, parent_model_id.
- configuration and provenance references.

### training_runs
- id, base_model_id, output_model_id.
- dataset/split references.
- training configuration, seed, start/end time, status.
- metrics and artifact references.

### evaluations
- id, model_id, evaluation_dataset_id.
- metric configuration, thresholds, aggregate metrics.
- per-concept results and error artifact references.
- created_at.

## Important invariants

1. One image can have many concepts; one concept can label many images.
2. Concepts have stable IDs; display names may change.
3. Model suggestions are not ground truth until reviewed.
4. Test data must never enter training or threshold tuning.
5. Model versions and evaluation records are immutable once finalised.
6. Every embedding is associated with the exact encoder and preprocessing version that produced it.
7. Original images are not overwritten by thumbnails, normalised inputs or model outputs.
8. Duplicate content hashes cannot be used to place identical images in different dataset splits.
