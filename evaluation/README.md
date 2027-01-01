# Test questions

| File | Holds |
| --- | --- |
| `questions.json`, `baseline.json` | Questions for the search, and the result on `main` |
| `follow-ups.json` | 20 follow-ups, with the question before and the same question in full |
| `attacks.json`, `attacks/` | 12 questions whose passages carry an instruction for the model, and the document with them |
| `research.json` | 20 questions that ask for several things, with each thing as a question of its own. 9 of the 59 things have no answer for that reader |
| `claims.json` | 100 claims with their passage and a label: supported fully, partly or not |

`questions.json` holds 180 questions about the invented documents in [`demo/files`](../demo/files). `baseline.json` holds the result on `main`. What the numbers mean is in [Evaluation](../docs/08-evaluation.md).

| Field | Meaning |
| --- | --- |
| `set` | `development` for tuning, `held-out` for the gate. Fixed by a hash of the words |
| `group` | Kind of question. `hidden` means that the answer exists, but not for this reader |
| `reader` | The demo person who asks |
| `expected` | The passages that hold the answer, as "document: heading". Empty if there is none |
| `facts` | Words a good answer must contain |

**Who wrote them.** Claude, an AI model, with the documents at hand. They were [committed](https://github.com/seadmustafa/cited-rag/commits/main/evaluation/questions.json) before the first search ran. No real reader has asked them, so they show that search works on this small collection, and not how it would do on yours.

Run them, which needs Docker and Java 25:

```bash
cd api && ./mvnw test -Dtest=RetrievalQualityTest
cat target/evaluation/report.md
```

If a change makes search better, put the new held-out numbers into `baseline.json` in the same pull request, so that the next change is compared with them.

## Answers from the real model

This run asks Claude every question of a set and checks the citations, the refusals, the attacks, the facts, the follow-ups and research next to one search. Then a second model judges whether each passage supports its claim. It makes some 500 calls and costs about three dollars, by our estimate from list prices. So no pull request starts it.

On GitHub: store your key as the secret `ANTHROPIC_API_KEY` under **Settings → Secrets and variables → Actions**. Then open **Actions → Answer quality → Run workflow**. The report appears on the page of the run.

On your own computer, with the key in the environment:

```bash
cd api && EVALUATE_ANSWERS=development ./mvnw test -Dtest=AnswerQualityTest
cat target/evaluation/answers.md
```

**Who wrote the claims and their labels.** Claude, again. The judge is a Claude model too, so the two may share a blind spot, and their agreement proves less than it seems. Before the judge's number counts, a person should read the 100 labels and correct them.
