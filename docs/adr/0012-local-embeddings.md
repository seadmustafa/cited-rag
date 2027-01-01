# ADR 12. Embeddings are computed locally, with an English model for now

**Status:** accepted in phase 2, confirmed in phase 3

## Context

Every passage needs a vector. Sending whole documents to an outside service for that would break [the promise](../03-architecture.md#context) that only the passages kept for a question leave the system. The plan named `multilingual-e5-small`.

## Decision

`e5-small-v2` runs inside the API with ONNX Runtime. Its files come from Maven Central as an ordinary dependency, in a fixed version. Nothing is downloaded when the application starts or when the tests run.

It understands English only. All demo documents are in English, and more languages are [not part of version 1](../01-product-brief.md). The multilingual model has the same number of dimensions and the same rules for its input, but we found no package of it on Maven Central. It would have to be downloaded from the Hugging Face hub and checked by us.

## Alternatives

| Option | For | Against |
| --- | --- | --- |
| `multilingual-e5-small` | Other languages | A download of about half a gigabyte to host and verify, for no document that needs it today |
| Spring AI's own ONNX class | Less code | Downloads its model, and an engine for the tensors, at the first start |
| An outside embedding service | Better models, no memory used here | Whole documents leave the system |
| **`e5-small-v2` from Maven Central** | Fixed version, works without network | English only |

## Consequences

- The class [`LocalEmbedding`](../../api/src/main/java/io/github/seadmustafa/citedrag/models/LocalEmbedding.java) implements Spring AI's `EmbeddingModel`, so the rest of the code does not know which model it is.
- Each version stores the name of its model. Vectors of two models cannot be compared, so a change means computing all of them again from the stored text.
- If documents in another language arrive, this decision is opened again.

## Measured in phase 3

Both models on the 79 development questions, with the same merge and re-ranker:

| | Meaning only | Merged | Re-ranked |
| --- | --: | --: | --: |
| `e5-small-v2` | 0.930 | 0.962 | 0.981 |
| `multilingual-e5-small` | 0.943 | 0.943 | 0.994 |

The difference is about one question, so the smaller model stays. It also shows that changing to the multilingual one later would cost nothing in quality for English.
