# ImageLearn — Roadmap

## Milestone 0 — Project foundation
- [x] Establish project objectives and architectural boundaries.
- [x] Define initial data and model contracts.
- [x] Confirm Android-only product direction.
- [x] Select native Kotlin/Compose application structure.
- [x] Set minimum API 26, compile/target SDK 36 and Java 17.
- [x] Add Gradle version catalog and Android build configuration.
- [x] Verify debug and signed release compilation in CI (artifact publication remains subject to GitHub storage quota).

## Milestone 1 — Android dataset manager
- [x] Create native Android project in Kotlin.
- [x] Import multiple images through Android's document picker.
- [x] Request persistent read access to selected content URIs where supported.
- [x] Compute SHA-256 hashes and skip duplicate image content.
- [x] Store image metadata in Room/SQLite.
- [x] Build reusable concept vocabulary.
- [x] Support multiple manual labels per image.
- [x] Record manual label provenance and confirmation status.
- [x] Browse imported images and edit their labels.
- [x] Add MIME/dimension validation, duplicate detection and per-file import diagnostics.
- [x] Generate cached thumbnails without modifying originals.
- [x] Handle missing/revoked source URIs and re-linking with SHA-256 verification.
- [ ] Add label aliases and advanced dataset filtering.
- [x] Add concept-name search to management, creation, image annotation and bulk assignment.
- [x] Show dataset statistics, per-concept counts and basic class-imbalance warnings.
- [x] Add persistent per-image train/validation/test split management.
- [ ] Add database migration tests and automated round-trip tests for the dataset archive format.
- [x] Add user-controlled, verified dataset ZIP backup/export.
- [x] Stage completed ZIP backups in app cache and publish only after archive creation and image-hash verification finish.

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
- [x] Add explicit Present / Not present / Unmarked concept annotations.
- [x] Calibrate a per-concept similarity threshold on validation annotations only.
- [x] Report per-concept precision, recall, F1 and confusion counts on held-out test annotations.
- [ ] Add macro/micro averages and mAP where appropriate.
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
