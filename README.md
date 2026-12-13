# ImageLearn

ImageLearn is an Android-only image-recognition dataset and model-development application. Its long-term goal is to let users build reusable visual-recognition models and export them for independent Android applications, including a semantic image-search gallery.

## Current status

**Milestone:** 2 — concept-only on-device recognition (in progress)  
**Implemented:** image import, persistent metadata, multi-label concepts, verified URI relinking, train/validation/test split management, dataset statistics and ZIP backup/export.

## Implemented

- Native Kotlin Android application using Jetpack Compose.
- Multi-image import through Android's document picker.
- Persistable read access to selected content URIs when supported.
- SHA-256 duplicate detection and image integrity checks during relinking/export.
- MIME/dimension validation with a pixel-count safety ceiling.
- Room persistence for image metadata, concepts and image-to-concept relationships.
- Reusable concepts and multiple independent manual labels per image.
- Label provenance and review status fields.
- Cached app-private thumbnails; originals are not re-encoded or modified.
- Reconnect missing source images only when their SHA-256 matches the stored record.
- Persistent per-image TRAIN, VALIDATION and TEST assignments.
- Dataset statistics, per-concept split counts and basic class-imbalance warnings.
- ZIP backup containing original image bytes and a versioned JSON manifest, including concepts, labels, provenance and split assignments.
- GitHub Actions debug and signed release APK compilation when signing secrets are configured.

## Concept recognition

- Recognition compares a selected image against concept names already created by the user.
- Results are ranked similarity suggestions only; they are never written to image labels.
- The MobileCLIP2-S0 model and tokenizer are downloaded on first use and stored in app-private storage.
- Model weights are provided by a third-party Hugging Face repository under Apple’s AMLR model licence; review the licence terms before redistributing the model or app.

## Dataset backup notes

Export streams the original image bytes into a temporary archive, verifies each SHA-256, and only then copies the completed ZIP to the destination selected through Android's document picker. An unavailable or modified source image causes the export to fail. The archive contains image bytes and metadata; device-specific content URIs are not portable and are not exported.

The current split assignment is deterministic and approximately 80/10/10 by hash bucket, not stratified. Small datasets can have missing validation/test coverage, and near-duplicate photographs are not yet grouped to prevent leakage.

## Build configuration

- Kotlin 2.5.0
- Android Gradle Plugin 9.5.0
- Gradle 9.6.0
- Room 2.8.5
- Compose UI 1.13.1 / Material 3 1.5.0
- Minimum Android API: 26
- Compile SDK: API 37.1
- Target SDK: API 36
- Java toolchain: 17

Release signing is configured through GitHub Actions secrets. The keystore and passwords must remain private and must never be committed to this repository.

## Not implemented yet

- Dataset archive restoration/import and round-trip tests.
- Label aliases, search and filtering.
- MobileCLIP2-S0 concept-only inference (initial integration in progress).
- On-device model customisation/training.
- Model evaluation and portable model export.
- The separate semantic-search gallery application.

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Roadmap](docs/ROADMAP.md)
- [Data model](docs/DATA_MODEL.md)
- [Model interface and package](docs/MODEL_INTERFACE.md)

The product is Android-only. Model training and inference must respect Android device constraints; no desktop product is planned.
