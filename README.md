# ImageLearn

ImageLearn is a local-first image-recognition dataset and model-development platform. Its long-term goal is to let users build reusable visual-recognition models and export them for independent applications, including semantic image-search galleries.

## Project status

**Phase:** Planning and foundation  
**Current milestone:** Milestone 1 — image dataset manager  
**Implementation status:** Not yet started

## Core principles

- Images can have multiple independent concept labels.
- Concepts are reusable across images and have stable identifiers.
- Automatically suggested labels are distinct from user-confirmed ground truth.
- Training, validation and test datasets remain logically separate.
- Model versions, training runs and evaluations are reproducible.
- The training application and consuming applications communicate through a documented model package and inference interface.
- Original images are preserved; derived thumbnails and embeddings are disposable/rebuildable.

## Planned capabilities

1. Import individual images and collections.
2. Manually assign reusable concept labels.
3. Suggest labels automatically using a pretrained vision-language model.
4. Train custom multi-label classifiers and, later, fine-tune encoders.
5. Evaluate against independently labelled test datasets.
6. Export and re-import portable model packages.
7. Power a separate semantic image-search application.

## Initial technical direction

- Python and PyTorch for model development and training.
- A modular application/data layer, with Android deployment evaluated as a target.
- SQLite for metadata and dataset relationships.
- Filesystem storage for original images and derived assets.
- ONNX as the initial model portability target, subject to model/operator compatibility tests.
- Pretrained vision-language encoders before considering training from scratch.

These are initial decisions, not irreversible constraints. See [Architecture](docs/ARCHITECTURE.md).

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Roadmap](docs/ROADMAP.md)
- [Data model](docs/DATA_MODEL.md)
- [Model interface and package](docs/MODEL_INTERFACE.md)

## Development rule

Do not begin model training until the dataset, label provenance, split isolation and evaluation contracts are defined and tested.
