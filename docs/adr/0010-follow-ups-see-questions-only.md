# ADR 10. A follow-up is rewritten from the reader's questions only

**Status:** accepted in phase 4. Whether the model call pays for itself is [not measured yet](../08-evaluation.md#follow-ups)

## Context

"And how fast is it paid?" cannot be searched alone. Something has to turn it into a full question. Usually the whole conversation goes to the model, including earlier answers and passages.

That brings two problems here. A planted instruction in a passage would get a second chance to steer the search. And an earlier answer may rest on a document the reader can no longer open.

## Decision

The rewriting step sees the new question and the reader's own earlier questions. It never sees an answer or a passage. Its output is one plain question, shown to the reader, who can choose to search for their own words instead.

The rewritten question is then an ordinary question, with a new search, the same permissions and the same evidence gate.

## Alternatives

| Option | For | Against |
| --- | --- | --- |
| Send the whole conversation | Understands "the second one you mentioned" | Document text reaches the search. Old access leaks into new answers |
| Keep the earlier passages as context | Cheaper | The answer may miss a better passage, and access is not checked again |
| **Rewrite from questions only** | Easy to test, nothing to leak | Cannot refer to words that appeared only in the answer |

## Consequences

- "What does the second point mean?" will not work. The reader has to name it.
- One more short model call for each follow-up. First questions do not pay for it.
- A wrong rewrite is visible, because the interface shows what was searched for.
