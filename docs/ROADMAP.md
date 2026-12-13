# ImageLearn — Roadmap

## Milestone 0 — Project foundation
- [x] Establish project objectives and architectural boundaries.
- [x] Define initial data and model contracts.
- [ ] Choose the first executable application target.
- [ ] Add development environment and automated checks.

## Milestone 1 — Dataset manager
- [ ] Create image import pipeline for individual files and folders/collections.
- [ ] Validate supported formats and reject malformed/oversized inputs safely.
- [ ] Compute content hashes and stable image identifiers.
- [ ] Generate thumbnails without modifying originals.
- [ ] Build reusable concept vocabulary.
- [ ] Support multiple labels per image.
- [ ] Record label provenance and review status.
- [ ] Support search/filtering and label correction.
- [ ] Add database migrations and backup/export.

**Exit criteria:** A user can import a collection, label images with reusable individual concepts, close/reopen the application, and retrieve the same dataset without losing originals or label provenance.

## Milestone 2 — Pretrained recognition
- [ ] Implement model adapter interface.
- [ ] Benchmark candidate pretrained vision-language models.
- [ ] Run inference on imported images automatically when enabled.
- [ ] Suggest multiple concepts with similarity/confidence metadata.
- [ ] Separate accepted, rejected and unresolved suggestions.
- [ ] Measure inference latency and memory use on target hardware.

**Exit criteria:** Imported images receive reviewable concept suggestions, with no suggestion silently treated as ground truth.

## Milestone 3 — Custom training
- [ ] Cache embeddings with encoder-version identifiers.
- [ ] Train a multi-label classifier on frozen embeddings.
- [ ] Add training/validation controls and reproducible run records.
- [ ] Version classifier weights and thresholds.
- [ ] Add replay/retraining support and regression checks.

**Exit criteria:** A custom classifier can be trained, saved, reloaded and shown to improve on a held-out validation set.

## Milestone 4 — Evaluation
- [ ] Import independent evaluation datasets and ground truth.
- [ ] Enforce train/validation/test separation and duplicate checks.
- [ ] Calculate precision, recall, F1, macro/micro averages and mAP where appropriate.
- [ ] Report per-concept performance and false positives/negatives.
- [ ] Compare model versions on the same frozen evaluation set.

**Exit criteria:** Evaluation is repeatable, versioned and cannot accidentally train on test examples.

## Milestone 5 — Export/import
- [ ] Define versioned package manifest.
- [ ] Export supported model components and metadata.
- [ ] Validate packages on import.
- [ ] Test inference parity before and after export.
- [ ] Document runtime and preprocessing requirements.

**Exit criteria:** An exported package can be imported by a clean consumer implementation and reproduce expected outputs within defined tolerances.

## Milestone 6 — Independent semantic gallery
- [ ] Load compatible model packages.
- [ ] Build and persist image embedding index.
- [ ] Encode text queries.
- [ ] Support individual and combined concepts.
- [ ] Rank results and expose similarity scores.
- [ ] Rebuild indexes when encoder compatibility changes.

## Milestone 7 — Advanced recognition
- [ ] Investigate encoder fine-tuning.
- [ ] Investigate open-vocabulary object detection.
- [ ] Investigate segmentation and region-level concepts.
- [ ] Benchmark approximate nearest-neighbour indexes.
- [ ] Expand Android acceleration/runtime support.

## Development policy

Complete and verify each milestone's exit criteria before treating the next milestone as stable. Avoid adding cloud infrastructure or advanced training complexity until a demonstrated requirement exists.
