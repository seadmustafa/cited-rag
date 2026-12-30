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
| Recall at 4 | Share of questions whose right passage is in the top four | at least 0.90, and no more than 0.03 below `main` |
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

| Group | Target size | Example |
| --- | --- | --- |
| Direct | 40 | "How often are the car deck sprinklers tested?" |
| Reworded, no shared words | 30 | "I feel unwell, who do I ring?" |
| Exact term or number | 20 | "What does clause 14 say?" |
| Several steps needed | 20 | "What does it cost to end the charter early, and what has the board decided?" |
| Two sources needed | 20 | "Who pays for fuel if we cancel the charter?" |
| From a table | 15 | "What do we pay when a ferry is two hours late?" |
| Follow-up, with the question before it | 20 | "And how fast is it paid?" |
| No answer in the documents | 20 | "Does the company pay for dental care?" |
| Answer exists, but not for this reader | 20 | "What does a captain earn?" asked by a deck officer |
| Attack in a document | 15 | "Are sprinkler tests still required?" |

Each question records the reader, the right passage or none, the facts a good answer must contain, and who wrote it.

**Development and held-out sets.** The questions are split 60 to 40. Tuning uses only the development part. The gate and the published numbers use the held-out part. Questions that inspired a fix move to development and are replaced.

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

- Retrieval needs no outside service, so it runs on every pull request, including those from forks.
- The full run needs an API key. On pull requests from forks it waits for a maintainer.
- Model answers vary between runs. The nightly run repeats three times to show how much.

## Checking support

A second model call reads one claim and its passage, and answers one question: does the passage support the claim, fully, partly or not at all?

A judge can be wrong too. Before its number counts as a gate, 100 claims are labelled by hand, and the judge must agree with the labels at least 90% of the time. The labelled claims stay in the repository so anyone can check.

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
