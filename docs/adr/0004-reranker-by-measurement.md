# ADR 4. The re-ranker is chosen by measurement

**Status:** open, decided in task 3.5

## Context

A re-ranker reads the question and a passage together, which is more accurate than comparing two vectors, and slower. It is not clear which kind is worth its cost here.

## Candidates

| Option | For | Against |
| --- | --- | --- |
| None | Fastest | Relies on fusion alone |
| Local cross-encoder, such as `bge-reranker-v2-m3` | Text stays on the server, no cost per call | May be slow without a GPU |
| `DecisionDocumentReranker` in Spring AI | Little code | One model call per passage, so cost, delay, and more text sent out |

## How it will be decided

All three run on the same development questions. The winner has the best mean reciprocal rank among those that keep retrieval under 400 ms at the 95th percentile. If the gain over "none" is under 0.03, there will be no re-ranker. The result is confirmed once on the held-out set.
