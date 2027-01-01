# ADR 4. The re-ranker is chosen by measurement

**Status:** accepted, decided in phase 3

## Context

A re-ranker reads the question and a passage together, which is more accurate than comparing two vectors, and slower. It was not clear which kind is worth its cost here. So the rule was written down before anything was measured:

> All run on the same development questions. The winner has the best mean reciprocal rank among those that keep retrieval under 400 ms at the 95th percentile. If the gain over "none" is under 0.03, there will be no re-ranker. The result is confirmed once on the held-out set.

## Measured

79 development questions, two threads of a server processor, no graphics card. "Long" means passages of about 300 tokens, which our splitting rules allow and the short demo documents never reach.

| Model | Passages | Recall at 4 | Rank | 95th percentile | Long passages |
| --- | --: | --: | --: | --: | --: |
| None | | 0.96 | 0.866 | | |
| `ms-marco-MiniLM-L6-v2`, 8 bit | 10 | 0.98 | 0.926 | 110 ms | 340 ms |
| `ms-marco-MiniLM-L6-v2`, 8 bit | 20 | 0.97 | 0.925 | 290 ms | 780 ms |
| `ms-marco-MiniLM-L12-v2`, 8 bit | 10 | 0.96 | 0.938 | 240 ms | 820 ms |
| `ms-marco-MiniLM-L12-v2` | 10 | 0.97 | 0.945 | 260 ms | 780 ms |
| `gte-reranker-modernbert-base`, 8 bit | 20 | 0.97 | 0.907 | stopped after 85 s | |

Two candidates have no numbers. `bge-reranker-v2-m3`, 570 MB in 8 bits, had not finished the questions after 85 seconds, so it is far from the time limit without a graphics card. Spring AI's `DecisionDocumentReranker` needs a paid model call for each passage and sends more text out. It would have to win clearly, and there is little left to win.

## Decision

**`ms-marco-MiniLM-L6-v2` in 8 bits, on the best ten passages.** The larger L12 has a rank that is 0.02 better, about one or two questions. But with passages of ordinary length it takes twice the time we allow, so it passes only because the demo documents are short. The rule says "keep retrieval under 400 ms", and we read it for real documents.

On the held-out questions, recall rose from 0.938 to 0.964 and the rank stayed at 0.896. So the re-ranker brings more right passages into the top four, and the gain in rank was not confirmed.

## Consequences

- The model is 23 MB. The build fetches it from Hugging Face, at one commit and with a checksum, and keeps it in the local Maven repository. So the first build needs access to `huggingface.co`. Nothing is downloaded at run time.
- Text stays on the server, and there is no cost per call.
- If it fails, the merged order is used.
- It understands English only, like the [embedding model](0012-local-embeddings.md).
- The gain is small on this collection. If it does not grow with real documents, removing the re-ranker is one setting.
