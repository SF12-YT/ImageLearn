# ImageLearn — Data Model

This document describes the logical model and the current Room implementation (schema version 2).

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

## Dataset split behaviour

New imports receive a deterministic split derived from the first eight hexadecimal characters of their SHA-256 hash: 80% TRAIN, 10% VALIDATION and 10% TEST by bucket. Users can change an individual image's split in the dataset list. The assignment survives restarts and the v1-to-v2 migration places existing records in TRAIN. Exact duplicate content is rejected during import, preventing the same file from entering multiple splits.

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
