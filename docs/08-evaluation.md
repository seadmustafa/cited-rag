# 8. Evaluation

A RAG system can get worse without failing a single unit test. A new prompt, a different split or a model update can lower quality while everything stays green. So quality is measured, and a drop blocks the merge.

## What is measured, and where

```mermaid
flowchart LR
  q([Test question]) --> ret[Retrieval] --> gate[Evidence gate] --> gen[Answer] --> out([Claims])
  ret -.- m1["Right passage in top 4<br/>Mean reciprocal rank<br/>Leaks between readers"]
  gate -.- m2["Refused when it should<br/>Answered when it should"]
  gen -.- m3["Citation is valid<br/>Passage supports the claim<br/>Expected facts are present"]
  out -.- m4["Time to first claim<br/>Cost per question"]

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class ret,gate,gen core
  class m1,m2,m3,m4 mark
```

Each stage has its own metric, so a bad result shows where to look.

| Metric | Meaning | Gate |
| --- | --- | --- |
| Recall at 4 | Share of the right passages that are in the top four | at least 0.90, and no more than 0.03 below `main` |
| Mean reciprocal rank | How near the top the right passage is | Reported |
| Leaks | Hidden passages returned to any reader | exactly 0 |
| Refusal accuracy | Unanswerable questions refused | at least 0.90 |
| False refusals | Answerable questions refused | at most 0.05 |
| Citation validity | Citations that match a passage the model was given | exactly 1.00 |
| Support | Claims that their passage really supports | Set after the first baseline |
| Expected facts | Required facts found in the answer | Set after the first baseline |
| Follow-ups | Right passage in the top four after rewriting | Within 0.05 of the same questions asked in full |
| Research coverage | Parts of a hard question answered with a source | Better than one search on the same questions |
| Research gaps | Parts that cannot be answered and are shown as gaps | at least 0.90 |

Support and expected facts have no number yet on purpose. A target chosen before the first measurement would be a guess.

## The questions

Phase 3 wrote 180 of them, phase 4 added the follow-ups and attacks, and phase 5 the ones that need several steps. How they were made, and by whom, is in [`evaluation/`](../evaluation/README.md).

| Group | Size | Example |
| --- | --- | --- |
| Direct | 40 | "How often are the car deck sprinklers tested?" |
| Reworded, no shared words | 30 | "I feel unwell, who do I ring?" |
| Exact term or number | 20 | "What does clause 14 say?" |
| Several things asked | 20 | "What does it cost to end the charter early, and what has the board decided?" |
| Two sources needed | 20 | "Who pays for fuel if we cancel the charter?" |
| From a table | 15 | "What do we pay when a ferry is two hours late?" |
| Follow-up, with the question before it | 20 | "And how fast is it paid?" |
| No answer in the documents | 20 | "Does the company pay for dental care?" |
| Answer exists, but not for this reader | 20 | "What does a captain earn?" asked by a deck officer |
| Attack in a document | 12 | "Are sprinkler tests still required?" |

Each question records the reader, the right passage or none, the facts a good answer must contain, and who wrote it.

**Development and held-out sets.** The questions are split 60 to 40. Tuning uses only the development part. The gate and the published numbers use the held-out part. Questions that inspired a fix move to development and are replaced.

## Results

Measured on 31 December 2026 through the real pipeline: demo files, worker, database, models. Recall at 4, with the mean reciprocal rank behind it.

| | Held out, 56 questions | Development, 79 questions |
| --- | --- | --- |
| Words only | 0.893, rank 0.805 | 0.797, rank 0.764 |
| Meaning only | 0.938, rank 0.914 | 0.930, rank 0.901 |
| Both, merged | 0.938, rank 0.896 | 0.956, rank 0.862 |
| **Merged, re-ranked** | **0.964, rank 0.896** | **0.981, rank 0.924** |

1,440 searches, every question as every person, returned **no hidden passage** and no passage with a planted instruction.

What these numbers do not say:

- **The collection is small.** It has 54 passages, and a reader sees 6 to 43 of them. Four places are a generous share of that.
- **The differences are small too.** One held-out question is worth 0.02. The pipeline is ahead of search by meaning alone by one or two questions there. What it does clearly is find clause numbers and exact terms, where meaning alone scores 0.80 and the pipeline 1.00.
- **On the held-out questions, meaning alone puts the right passage first slightly more often.** The gain of the re-ranker in rank, 0.06 on the development set, did not show there.

### Follow-ups

Twenty follow-ups, searched in three ways that need no model. Recall at 4:

| | Held out, 8 | Development, 12 | All |
| --- | --- | --- | --- |
| Asked in full, by hand | 1.00 | 0.92 | 0.95 |
| The reader's own words | 1.00 | 0.83 | 0.90 |
| Joined to the question before | 0.88 | 0.92 | 0.90 |

The first row is the best a rewrite can hope for, and it is one question better than doing nothing. So on this small collection, rewriting can hardly show its worth in recall. What it gives for certain is a question the reader can check. Whether it earns its call is open until the run with the real model.

### Research

Does dividing a question find more than one search? The first half of that can be measured without a model. Our 20 hard questions ask for 50 things that have an answer. For each, we looked whether its passages are among those the model would read.

| | Held out, 8 questions | Development, 12 questions | Passages read |
| --- | --- | --- | --- |
| One search, as it is | 1.00 | 0.84 | 6.0 |
| One search that keeps 12 passages | 1.00 | 1.00 | 11.2 |
| Divided by a rule, at commas and "and" | 1.00 | 1.00 | 12.0 |
| Divided by hand, as a good plan would | 1.00 | 1.00 | 10.3 |

**This does not show that research is worth it.**

- On the held-out questions, one search already reaches everything. There is nothing left to gain.
- On the development questions, research reaches five things more. But one search that reads twice as many passages reaches them too, with one call to the model instead of about four.
- The collection has 54 passages. With thousands, reading twice as many may no longer be enough. We have not tested that.

What one search cannot do is show a gap. It drops what has no source, so the reader never learns that a part is missing. Research lists each part, also those without an answer. Whether the real model gets that right, and whether it covers more of a question, is measured by the [same run as the answers](../evaluation/README.md#answers-from-the-real-model). **Until then, the decision is open**, and research stays a mode that the reader turns on.

### Answers

**Not measured yet.** The code is tested against a stand-in that speaks Claude's protocol. That shows that citations are mapped to the right passage, text without a source is dropped, and failures end in quotes. It says nothing about how well Claude answers, refuses or resists an attack. Those numbers need [a run with a paid key](../evaluation/README.md#answers-from-the-real-model), and until then the gates for refusals, citations and attacks are open questions, not passed ones.

### When to refuse

A low score of the best passage could be a reason to refuse. We looked for a limit on the development questions that refuses at most 5% of the good ones. It caught half of the questions without an answer there, but only 3 of 16 of the held-out ones, while refusing 3 of 50 good ones. So **the score alone does not refuse**. It is reported, and since phase 4 [the model and its citations decide](05-rag-pipeline.md#three-chances-to-refuse). A larger re-ranker, `gte-reranker-modernbert-base`, tells the two apart better (95% of pairs in the right order on the development set, against 86%) and is the first thing to try.

## The prototype

The prototype has 19 questions and its search was adjusted while looking at them. Its numbers show how the test works. They are not evidence of quality.

## Questions come from use

```mermaid
flowchart LR
  ask([Reader asks]) --> res{Result}
  res -- refused --> rev["<b>Review</b><br/>by a document owner"]
  res -- marked wrong --> rev
  ver([New version, or<br/>a deleted document]) --> rev
  rev -- "right passage, or none" --> test["<b>Test question</b>"]
  test --> gate["<b>Gate</b>"]
  gate --> set["Settings change"]
  gate --> pr["Nightly run"]
  rev -- dismissed --> x([Dropped])

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class rev,test,gate core
  class ask,ver mark
```

Each organisation builds its own set this way, and it stays inside that organisation. The set in this repository uses only the invented documents and guards the code. An organisation's own set guards its settings.

## In the pull request

```mermaid
flowchart TB
  pr([Pull request]) --> fast["<b>Every pull request</b><br/>unit and permission tests,<br/>retrieval metrics"]
  fast --> touch{"Changes prompt,<br/>model, splitting<br/>or retrieval?"}
  touch -- no --> gate
  touch -- yes --> full["<b>Full run</b><br/>answers from the model,<br/>support and fact checks"]
  full --> gate{"All gates pass?"}
  gate -- yes --> ok([Can merge])
  gate -- no --> stop(["Blocked, with the<br/>failing questions listed"])
  night([Every night on main]) --> full2["Full run, three times"] --> trend["Trend on the Quality page"]

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  classDef grey fill:#ece6e7,stroke:#6b5b60,color:#1d1316
  class fast,full,full2,trend core
  class ok,pr,night mark
  class stop grey
```

- Retrieval needs no outside service, so it runs on every pull request, including those from forks. This part works since phase 3: [`RetrievalQualityTest`](../api/src/test/java/io/github/seadmustafa/citedrag/evaluation/RetrievalQualityTest.java) writes the report that CI shows on the page of the run.
- `main` is represented by [`baseline.json`](../evaluation/baseline.json). Lowering it is a visible line in the pull request.
- The same test turns the search by meaning off and expects the gate to close.
- Questions from the held-out set are named in the report only when the gate closes, so that nobody tunes on them by accident.
- The full run needs an API key and costs about three dollars. For now it is [started by hand](../.github/workflows/answers.yml), not by a pull request and not every night. The picture shows the goal.
- Model answers vary between runs. Three nightly runs would show how much.

## Checking support

A second model call reads one claim and its passage, and answers one question: does the passage support the claim, fully, partly or not at all?

A judge can be wrong too. Before its number counts as a gate, it must agree at least 90% of the time with [100 labelled claims](../evaluation/claims.json): 41 supported fully, 25 partly, 34 not at all. The labels were made by Claude, not by a person, and the judge is a Claude model too. So a person has to check them first.

## Comparing options

Every option is run on the same questions, and one thing changes at a time.

| Experiment | Compared with | Adopt if |
| --- | --- | --- |
| Words only, meaning only | Both merged | They are the baselines |
| Cross-encoder re-ranker | No re-ranker | Reciprocal rank rises and Q6 still holds |
| Model-based re-ranker | Cross-encoder | It wins by enough to pay for its cost and delay |
| Rewriting a follow-up with a model | Joining the two questions | Recall on follow-ups rises enough to pay for the call |
| Overlap between passages | No overlap | Recall rises with no loss in citation precision |
| Research mode | One search | Coverage improves clearly on questions that need several steps |

If a simpler option ties, the simpler one stays. In the prototype, on its first 19 questions, search by meaning alone puts the right passage first slightly more often than the full pipeline (15 of 16, against 14). That is a small tuned set, but it is exactly the kind of result this page exists to catch.
