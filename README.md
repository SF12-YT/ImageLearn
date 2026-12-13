# ImageLearn

ImageLearn is an Android-only image-recognition dataset and model-development application. Its long-term goal is to let users build reusable visual-recognition models and export them for independent Android applications, including a semantic image-search gallery.

## Current status

**Milestone:** 1 — Android dataset manager  
**Current implementation:** Initial Android app scaffold, image import, Room persistence, reusable concepts and manual multi-label assignment.

## Implemented in the initial app

- Native Kotlin Android application using Jetpack Compose.
- Android document picker for selecting multiple images.
- Persisted read access to selected content URIs when the provider supports it.
- SHA-256 duplicate detection.
- Basic MIME/dimension validation, including a pixel-count safety ceiling.
- Room database for image metadata, reusable concepts and image-to-concept relationships.
- Multiple independent manual labels per image.
- Label provenance fields, initially set to manual/confirmed.
- Image browsing with previews loaded from the original content URI.

Original image files are not copied or modified. The database retains the content URI and hash; the selected storage provider must remain accessible.

## Build configuration

- Kotlin 2.5.0
- Android Gradle Plugin 9.5.0
- Gradle 9.6.0
- Room 2.8.5
- Compose UI 1.13.1 / Material 3 1.5.0
- Minimum Android API: 26
- Compile/target SDK: 36
- Java toolchain target: 17

The project currently contains the Gradle wrapper distribution configuration. If wrapper launch scripts are not present in your checkout, use a local Gradle 9.6.0 installation or Android Studio's configured Gradle installation to sync and build.

## Next work

1. Add automated build verification and import tests.
2. Generate cached thumbnails and handle unavailable source URIs.
3. Add label search/filtering, aliases and dataset/split management.
4. Add backup/export before beginning model work.

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Roadmap](docs/ROADMAP.md)
- [Data model](docs/DATA_MODEL.md)
- [Model interface and package](docs/MODEL_INTERFACE.md)

The product is Android-only. Model training and inference must respect Android device constraints; no desktop product is planned.
