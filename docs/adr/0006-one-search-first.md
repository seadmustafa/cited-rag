# ADR 6. One search per question, no agent at first

**Status:** proposed

## Context

An agent can split a question, search several times and decide when to stop. That can help with questions that need several sources. It also adds cost, delay and more ways to fail.

## Decision

The first release runs a fixed pipeline: one search, one answer.

## Consequences

- Every run of the same question follows the same steps, so it can be tested and explained.
- The model has no tools, which limits what a planted instruction can do.
- The test set has a group of two-source questions. If they stay weak after phase 4, planned searches are tried as an experiment and adopted only if that group improves clearly.
