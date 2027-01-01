# ADR 6. Research is a separate, bounded mode

**Status:** accepted for building, in phase 5. Whether it ships is [still open](../08-evaluation.md#research). Replaces the earlier decision to leave multi-step search out of the first release.

## Context

"What does it cost to end the charter early, and what has the board decided?" needs two documents, and the first one points to a further clause. One search rarely finds all of it. A free-running agent could, but it costs more, takes longer and is harder to test.

## Decision

Keep the fixed pipeline for ordinary questions. Add a **Research** mode that the reader turns on. A planner splits the question into steps. Each step is an ordinary search with the same permission filter and the same evidence gate. A finding may add a step, for example when a clause names another clause. A run stops at six steps.

## Alternatives

| Option | For | Against |
| --- | --- | --- |
| One search only | Simple, cheap | Weak on questions that need several sources |
| Model decides for every question | Nothing for the reader to choose | Slower and dearer for simple questions, and quality varies |
| **Separate mode with a step limit** | Predictable cost, every step visible and testable | The reader has to choose |

## Consequences

- The planner returns questions, not queries, SQL or tool calls. A planted instruction can at most cause a useless search inside the reader's own permissions.
- A step that finds nothing is shown as a gap. The answer never hides it.
- Cost has a ceiling: a run costs at most about six ordinary questions.
- Cost has a second limit: each step sets its own cost aside, so a run stops paying when the organisation's month is used up. The steps that are left are quoted.
- Questions that ask for several things have their own group in the evaluation. Research must beat a single search there, or it does not ship. Without a model we know that one search which reads 12 passages reaches as much on our small collection.
