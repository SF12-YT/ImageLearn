# ImageLearn — Roadmap

## Milestone 0 — Project foundation
- [x] Establish project objectives and architectural boundaries.
- [x] Define initial data and model contracts.
- [x] Confirm Android-only product direction.
- [ ] Select Android project structure, minimum SDK and build tooling.
- [ ] Add development environment and automated checks.

## Milestone 1 — Android dataset manager
- [ ] Create native Android project in Kotlin.
- [ ] Build image import using Android's Photo Picker / Storage Access Framework.
- [ ] Validate supported formats and reject malformed/oversized inputs safely.
- [ ] Compute content hashes and stable image identifiers.
- [ ] Generate thumbnails without modifying originals.
- [ ] Persist metadata with Room/SQLite.
- [ ] Build reusable concept vocabulary.
- [ ] Support multiple labels per image.
- [ ] Record label provenance and review status.
- [ ] Support browsing, search/filtering and label correction.
- [ ] Handle persisted URI permissions and missing source files.
- [ ] Add database migrations and a user-controlled backup/export path.

**Exit criteria:** A user can import a collection from Android storage, label images with reusable individual concepts, close/reopen the app, and retrieve the same dataset without losing originals or label provenance.

## Milestone 2 — On-device pretrained recognition
- [ ] Implement a Kotlin-facing model adapter interface.
- [ ] Benchmark mobile-capable pretrained vision-language models.
- [ ] Benchmark LiteRT and ONNX Runtime Mobile compatibility.
- [ ] Run inference on imported images when enabled.
- [ ] Suggest multiple concepts with score semantics and model provenance.
- [ ] Separate accepted, rejected and unresolved suggestions.
- [ ] Measure latency, memory, battery and thermal behaviour on target Android devices.

**Exit criteria:** Imported images receive reviewable concept suggestions, with no suggestion silently treated as ground truth.

## Milestone 3 — Model customisation
- [ ] Determine a feasible Android training approach.
- [ ] Cache embeddings with encoder-version identifiers.
- [ ] Train/customise a multi-label classifier if device/runtime constraints permit.
- [ ] Add training/validation controls and reproducible run records.
- [ ] Version classifier weights and thresholds.
- [ ] Add replay/retraining support and regression checks.

**Exit criteria:** A custom model can be trained or customised through the supported workflow, saved, reloaded and shown to improve on a held-out validation set.

## Milestone 4 — Evaluation
- [ ] Import independent evaluation datasets and ground truth.
- [ ] Enforce train/validation/test separation and duplicate checks.
- [ ] Calculate precision, recall, F1, macro/micro averages and mAP where appropriate.
- [ ] Report per-concept performance and false positives/negatives.
- [ ] Compare model versions on the same frozen evaluation set.

**Exit criteria:** Evaluation is repeatable, versioned and cannot accidentally train on test examples.

## Milestone 5 — Android model export/import
- [ ] Define versioned package manifest.
- [ ] Export supported model components and metadata.
- [ ] Validate packages on import.
- [ ] Test inference parity in the Android runtime.
- [ ] Document runtime and preprocessing requirements.

**Exit criteria:** An exported package can be imported by a clean Android consumer app and reproduce expected outputs within defined tolerances.

## Milestone 6 — Independent Android semantic gallery
- [ ] Create a separate Android gallery application.
- [ ] Load compatible model packages.
- [ ] Build and persist image embedding index.
- [ ] Encode text queries.
- [ ] Support individual and combined concepts.
- [ ] Rank results and expose similarity scores.
- [ ] Rebuild indexes when encoder compatibility changes.

## Milestone 7 — Advanced recognition
- [ ] Investigate encoder fine-tuning only if feasible on target devices.
- [ ] Investigate open-vocabulary object detection.
- [ ] Investigate segmentation and region-level concepts.
- [ ] Benchmark approximate nearest-neighbour indexes for large galleries.
- [ ] Expand Android acceleration/runtime support.

## Development policy

Complete and verify each milestone's exit criteria before treating the next milestone as stable. The product remains Android-only. Avoid adding cloud infrastructure or desktop product requirements unless a demonstrated technical need makes them unavoidable.
