# ImageLearn

ImageLearn is an Android-only image-recognition dataset and model-development application. Its long-term goal is to let users build reusable visual-recognition models and export them for independent Android applications, including a semantic image-search gallery.

## Project status

**Phase:** Planning and foundation  
**Current milestone:** Milestone 1 — Android dataset manager  
**Implementation status:** Not yet started

## Core principles

- The application is built for Android; there is no desktop product target.
- Images can have multiple independent concept labels.
- Concepts are reusable across images and have stable identifiers.
- Automatically suggested labels are distinct from user-confirmed ground truth.
- Training, validation and test datasets remain logically separate.
- Model versions, training runs and evaluations are reproducible.
- Exported model packages have a documented format and Android inference contract.
- Original images are preserved; derived thumbnails and embeddings are rebuildable.

## Planned capabilities

1. Import images and collections from Android storage.
2. Manually assign reusable concept labels.
3. Suggest labels automatically using a compatible on-device vision model.
4. Train/customise multi-label recognition models, subject to Android runtime feasibility.
5. Evaluate against independently labelled test datasets.
6. Export and re-import portable model packages.
7. Power a separate Android semantic image-search gallery.

## Initial technical direction

- Kotlin and native Android APIs for the application.
- Android Storage Access Framework / Photo Picker for user-controlled image import.
- Room (SQLite) for metadata and dataset relationships.
- App-private filesystem storage for derived assets and model files; preserve source images.
- Benchmark Android-compatible inference runtimes (LiteRT and ONNX Runtime Mobile are candidates).
- Prefer pretrained mobile-capable vision encoders; do not train an encoder from scratch unnecessarily.
- Investigate on-device training/customisation before choosing a training implementation.

These are initial directions, not irreversible constraints. See [Architecture](docs/ARCHITECTURE.md).

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Roadmap](docs/ROADMAP.md)
- [Data model](docs/DATA_MODEL.md)
- [Model interface and package](docs/MODEL_INTERFACE.md)

## Development rule

Do not begin model training until the dataset, label provenance, split isolation, Android runtime constraints and evaluation contracts are defined and tested.
