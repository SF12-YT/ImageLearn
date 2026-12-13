# ImageLearn — Model Interface and Export Contract

## 1. Purpose

The model interface isolates application code from model-specific implementations. A consumer must be able to load a supported model package and run inference without the original training application.

## 2. Recognition adapter responsibilities

A model adapter should expose:

- Model identity and version.
- Supported input formats and dimensions.
- Preprocessing configuration.
- Image embedding extraction, if supported.
- Text embedding extraction, if supported.
- Concept prediction, if supported.
- Output dimensions and numeric type.
- Runtime requirements and supported execution providers.

Not every model supports every capability. Capabilities must be declared rather than inferred.

## 3. Prediction semantics

Keep these values distinct:
- Similarity score: relative image/text embedding similarity.
- Classifier logit: unnormalised classifier output.
- Calibrated probability: probability estimate only when calibration has been performed and documented.
- Decision: concept accepted/rejected according to a specified threshold or policy.

Never label a raw similarity score as a probability.

Multi-label prediction permits multiple concepts to be positive for one image.

## 4. Package layout

Illustrative package:

    ImageLearnModel/
      manifest.json
      model/
        image_encoder.onnx
        text_encoder.onnx
        classifier.onnx
      config/
        preprocessing.json
        model_config.json
        vocabulary.json
      metadata/
        training_info.json
        evaluation.json

Components are optional according to declared capabilities. A classifier-only package may not include a text encoder; an embedding-search package must include compatible image and text encoders or another documented text-query encoder.

## 5. Manifest requirements

The manifest should include:
- Package schema version.
- Model ID, name and semantic version.
- Architecture and source model identifier.
- Declared capabilities.
- Artifact filenames and cryptographic hashes.
- Input tensor names, shapes, data types and layouts.
- Image preprocessing and tokenizer identifiers/configuration.
- Embedding dimension, normalisation and similarity metric.
- Encoder compatibility identifier.
- Runtime/operator requirements.
- Label vocabulary version and stable concept IDs, if applicable.
- Licence and attribution information for base model and derived weights.
- Training provenance and evaluation references.

## 6. Compatibility

Image and text embeddings are comparable only when produced by compatible encoders and matching preprocessing/tokenisation contracts.

A classifier-head change does not necessarily invalidate image embeddings. An image-encoder change generally does.

## 7. Safe package import

- Reject path traversal and unexpected files.
- Verify hashes and manifest schema.
- Enforce configurable file-size and tensor-shape limits.
- Do not execute package-supplied scripts.
- Load only supported model formats.
- Record package origin and licence metadata.

## 8. Export verification

For each supported package:
1. Run a fixed representative input set before export.
2. Export the model.
3. Load it in the intended runtime.
4. Compare output tensor shapes and numerical tolerances.
5. Verify preprocessing and tokenisation parity.
6. Record runtime and device details.

An export is not considered compatible merely because the file was created successfully.
