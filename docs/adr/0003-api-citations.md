# ADR 3. Citations come from the Claude API, not from the prompt

**Status:** proposed, to be confirmed by task 4.1

## Context

The common approach asks the model to write markers such as `[2]`. The model can write a number that does not exist, or forget one.

## Decision

Turn on [citations](https://platform.claude.com/docs/en/build-with-claude/citations) in the Claude API and send each passage as its own document. The API returns each piece of text with pointers to the documents it used.

## Alternatives

| Option | For | Against |
| --- | --- | --- |
| Markers in the prompt | Works with any model | Can be invented, needs parsing |
| JSON answer with source ids | Easy to parse | Ids can still be wrong, and it cannot be combined with citations |
| Match sentences to passages afterwards | Works with any model | A guess about where the text came from |
| **Citations in the API** | Pointers are guaranteed to be valid | Ties this step to one provider |

## Consequences

- Structured outputs cannot be used in the same request. Refusals are decided by the evidence gate and the citation check.
- A valid pointer does not prove that the passage supports the claim. Support is measured separately.
- The step sits behind an interface, so another provider would need a new implementation, not a new design.
