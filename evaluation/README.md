# Test questions

`questions.json` holds 180 questions about the invented documents in [`demo/files`](../demo/files). `baseline.json` holds the result on `main`. What the numbers mean is in [Evaluation](../docs/08-evaluation.md).

| Field | Meaning |
| --- | --- |
| `set` | `development` for tuning, `held-out` for the gate. Fixed by a hash of the words |
| `group` | Kind of question. `hidden` means that the answer exists, but not for this reader |
| `reader` | The demo person who asks |
| `expected` | The passages that hold the answer, as "document: heading". Empty if there is none |
| `facts` | Words a good answer must contain. Used from phase 4 on |

**Who wrote them.** Claude, an AI model, with the documents at hand. They were [committed](https://github.com/seadmustafa/cited-rag/commits/main/evaluation/questions.json) before the first search ran. No real reader has asked them, so they show that search works on this small collection, and not how it would do on yours.

Run them, which needs Docker and Java 25:

```bash
cd api && ./mvnw test -Dtest=RetrievalQualityTest
cat target/evaluation/report.md
```

If a change makes search better, put the new held-out numbers into `baseline.json` in the same pull request, so that the next change is compared with them.
