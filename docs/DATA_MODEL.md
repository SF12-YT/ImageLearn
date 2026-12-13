# ImageLearn — Data Model

This document describes the logical model and the current Room implementation (schema version 4).

## Implemented Room entities

### image_assets
One record per unique imported image.
- id: UUID primary key.
- contentUri: Android content URI for the selected original.
- sha256: unique content hash used for duplicate detection.
- displayName, mimeType, width, height, sizeBytes.
- importedAt: Unix epoch milliseconds.
- datasetSplit: TRAIN, VALIDATION or TEST; persisted per image.

The original is not copied or modified. Access depends on the persisted URI grant and continued availability from its provider.

### concepts
Reusable vocabulary entries.
- id: UUID primary key.
- name: unique display name.
- createdAt: Unix epoch milliseconds.

Concept aliases and descriptions are planned but not implemented.

### image_concepts
Many-to-many relationship between images and concepts.
- Composite primary key: imageId, conceptId.
- source: initially MANUAL.
- reviewStatus: initially CONFIRMED.
- createdAt: Unix epoch milliseconds.

Foreign keys cascade when an image or concept is deleted. One image can have any number of independent concept labels.

### concept_feedback
Explicit per-image/per-concept annotation state used for evaluation.
- Composite primary key: imageId, conceptId.
- isPositive: true for Present, false for Not present.
- createdAt: Unix epoch milliseconds.

Unmarked pairs are absent from this table and are excluded from evaluation. Existing positive labels remain valid positives for compatibility with datasets created before schema version 4.

## Dataset split behaviour

New imports receive a deterministic split derived from the first eight hexadecimal characters of their SHA-256 hash: 80% TRAIN, 10% VALIDATION and 10% TEST by bucket. Users can change an individual image's split in the dataset list. The assignment survives restarts and the v1-to-v2 migration places existing records in TRAIN. Exact duplicate content is rejected during import, preventing the same file from entering multiple splits.

## Dataset backup format (implemented)

The user can export a ZIP archive through Android's document picker. The archive contains:
- `manifest.json`, with format identifier `ImageLearnDataset` and `formatVersion: 1`.
- `images/`, containing the original image bytes (not thumbnails or re-encoded copies).
- Image IDs, original display names, MIME types, dimensions, sizes, SHA-256 hashes, import timestamps and split assignments.
- Concept IDs, names and creation timestamps.
- Per-image label references, including concept IDs/names, source, review status and creation timestamps.
- Explicit positive/negative concept feedback, including image ID, concept ID, polarity and timestamp.

Export streams image data instead of loading complete files into memory and verifies each image's SHA-256 against the database before completing the archive. If a source URI is unavailable or its content no longer matches the recorded hash, the export reports failure rather than presenting a partial archive as a valid backup. Android content URIs are deliberately not exported because they are device/provider-specific.

## Planned entities

- concept_aliases: alternative terms and locale.
- datasets: named collections with train, validation, test or inference-only purpose.
- dataset_members: image membership and split provenance.
- models: immutable model-version registry.
- training_runs: reproducible customisation history.
- evaluations: frozen evaluation results and per-concept metrics.

## Important invariants

1. Content hashes are unique in the local image table.
2. Concepts have stable IDs; display names may change in a future migration.
3. Model suggestions must remain distinct from confirmed ground truth.
4. Test data must never enter training or threshold tuning.
5. Every embedding is associated with the exact encoder and preprocessing version that produced it.
6. Original images are not overwritten by thumbnails, normalised inputs or model outputs.
7. Identical image content must not be assigned across different dataset splits; exact duplicate imports are rejected.
8. Database schema changes require explicit Room migrations once user data exists.
9. Evaluation thresholds are selected using validation annotations only; test annotations are reserved for final metrics.
10. An unmarked image/concept pair is not assumed to be negative.
