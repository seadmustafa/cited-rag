# 5. RAG pipeline

## From file to passages

```mermaid
flowchart LR
  up([Upload]) --> check{"Known file?<br/>same sha256"}
  check -- yes --> stop([Refused, 409])
  check -- no --> parse["<b>Parse</b><br/>text, boxes, headings,<br/>tables, page numbers"]
  parse --> split["<b>Split</b><br/>by heading, then paragraph.<br/>Tables stay whole"]
  split --> flag["<b>Flag</b><br/>instruction-like text"]
  flag --> embed["<b>Embed</b><br/>local model, in batches"]
  embed --> store[("<b>Store</b><br/>one transaction")]
  store --> live([Version goes live])
  parse -. fails .-> bad["Job failed,<br/>reason shown to owner"]

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class parse,split,flag,embed,store core
  class up,live mark
```

A version goes live only when every passage is stored. Readers never search half a document.

Built in phase 2, in the module [`ingestion`](../api/src/main/java/io/github/seadmustafa/citedrag/ingestion).

### Reading a file

| File | How | Limits |
| --- | --- | --- |
| PDF | Letters with their positions become lines, columns, paragraphs, tables and headings. Size and weight of the letters decide what is a heading. Words divided at the end of a line are joined. Text across the page, such as a stamp, is left out | Scans are refused. Tables are found by their gaps, so a table with merged cells can come out as text |
| Word | Styles, numbering and tables as Word stores them, without tracked deletions. Pages follow Word's own notes of where they ended | Headers, footers and footnotes are not read. The page layout is ours, not Word's |
| Markdown | Its structure | No pages of its own, so ours |

A file may have 20 MB and 500 pages, and reading it may take 60 seconds. All three are settings.

### Splitting rules

| Rule | Reason |
| --- | --- |
| Start a new passage at each heading | A citation should land on one topic |
| Aim for 80 to 300 tokens, never over 450 | The embedding model reads up to 512 tokens, and the heading needs room |
| Never cross a page | A citation names one page |
| Keep a table whole, with its header row | A row without its header means nothing |
| Split an oversized table by rows and repeat the header | Same reason |
| Add the heading path to the text that is embedded | "5. Fuel" says more than the paragraph alone |
| No overlap | Overlap makes two passages compete for one citation. Revisit if tests show lost context |

The size counts tokens of the embedding model itself. A short section stays short: two topics in one passage would be worse than a passage under 80 tokens.

### Embedding

The model is `e5-small-v2`. It was trained with a word in front of each text, so passages start with `passage: ` and questions with `query: `. Every vector has length 1. The version of a document stores the name of the model, so a change of model shows what has to be computed again. The choice is explained in [ADR 12](adr/0012-local-embeddings.md).

## From a follow-up to a question

```mermaid
flowchart LR
  q([Question]) --> f{"Follows an<br/>earlier one?"}
  f -- no --> s
  f -- yes --> r["<b>Rewrite</b><br/>sees both questions,<br/>nothing else"]
  r --> show["Show what will<br/>be searched for"] --> s["<b>Ordinary search</b><br/>same permissions, same gate"]
  show -. my words only .-> s

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  class r,s core
  class q,show mark
```

| Asked | After | Searched for |
| --- | --- | --- |
| "And how fast is it paid?" | "Can a passenger get a refund if fog cancels the crossing?" | "How soon is a refund paid?" |
| "Has it happened before?" | "What do I do if the bow door alarm sounds at sea?" | "When did the bow door alarm sound before?" |

If rewriting fails or takes too long, the reader's own words are searched. On our [20 follow-ups](08-evaluation.md#follow-ups) that is no worse than joining the two questions.

The rewriting step never sees an answer or a passage, for the reasons in [ADR 10](adr/0010-follow-ups-see-questions-only.md). Nothing from the earlier search is reused, so a follow-up cannot carry old access along.

## From question to evidence

```mermaid
flowchart TB
  q([Question]) --> scope["<b>Scope</b><br/>rows this reader may see"]
  scope --> m["<b>By meaning</b><br/>vector distance<br/>top 40"]
  scope --> w["<b>By words</b><br/>full-text rank<br/>top 40"]
  m --> f["<b>Merge</b><br/>reciprocal rank fusion"]
  w --> f
  f -- top 10 --> r["<b>Re-rank</b><br/>question and passage<br/>read together"]
  r -- top 6 --> g{"Anything<br/>to read?"}
  g -- no --> no([Refuse])
  g -- yes --> a["<b>Answer</b><br/>Claude, citations on"]
  a --> v{"Every claim<br/>has a valid source?"}
  v -- yes --> ok([Show claims])
  v -- none has --> no
  v -- some do --> drop["Drop claims<br/>without a source"] --> ok

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  classDef grey fill:#ece6e7,stroke:#6b5b60,color:#1d1316
  class scope,m,w,f,r,a core
  class ok,q mark
  class no,drop grey
```

The numbers were chosen on the development questions only, and are settings in [`application.yaml`](../api/src/main/resources/application.yaml). The [results](08-evaluation.md#results) show what each step adds.

### Why two searches

| Question | By words | By meaning |
| --- | --- | --- |
| "clause 11" | Finds the exact number | Often misses it |
| "How soon do people get their money back?" | Misses "Refunds are paid within seven days" | Finds it |

Scores from the two searches cannot be compared, so the merge uses only places. A passage at place `r` gains `1 / (10 + r)` from the search by meaning and half of that from the search by words, and its gains are added up. With equal weights, the search by words pushed good results for reworded questions out of the top four.

Both searches and the merge are one SQL statement, in [`Retrieval.java`](../api/src/main/java/io/github/seadmustafa/citedrag/retrieval/Retrieval.java). This is its shape:

```sql
with question as materialized (
  select cast(:vector as vector) as vector,
         replace(plainto_tsquery('english', :question)::text, '&', '|')::tsquery as words
), searchable as materialized (
  select p.id, p.embedding <=> q.vector as distance,
         case when p.words @@ q.words then ts_rank_cd(p.words, q.words) end as score
  from question q, document d
  join page g on g.version_id = d.current_version_id
  join passage p on p.page_id = g.id
  where d.archived_at is null and not p.suspicious
), meaning as (…the 40 nearest…), words as (…the 40 best…)
select …, coalesce(1.0 / (10 + m.place), 0) + coalesce(0.5 / (10 + w.place), 0) as merged_score
from meaning m full join words w using (id)
order by merged_score desc;
```

- **No permission is mentioned.** The statement runs as the reader, and [row-level security](04-data-model.md#permissions-in-the-database) decides what `searchable` holds.
- **The words of a question are joined with "or".** With "and", which is the default, three of four questions found nothing in the top four.
- **Passages with an instruction for a machine are left out here,** so they can never become evidence.
- **PostgreSQL's ranking is not BM25.** We also counted how rare each word is among the passages the reader may see. It made no difference here, so the built-in ranking stays.

**How it grows.** Every passage of the reader is compared, without an index. On a laptop-sized machine with four cores, the statement took about 0.4 seconds for 20,000 passages, which is some 2,000 pages, when every passage matched a word of the question. That is the limit in [Q6](01-product-brief.md) before the re-ranker has started, so a collection of that size needs the vector index of task 8.3.

### Reading the best few again

The re-ranker gets the ten best passages, each with its heading. It reads the question and the passage together, which the search by meaning cannot do. [ADR 4](adr/0004-reranker-by-measurement.md) says why this model and why ten.

## From evidence to claims

Each kept passage is sent as its own document, with [custom content](https://platform.claude.com/docs/en/build-with-claude/citations) holding one block. A citation then points to a document number, and the API maps that number to a passage id. The model never sees or writes an id, so it cannot invent one.

Two consequences shape the design:

1. **Citations and structured outputs cannot be used together** in the Claude API. So the refusal cannot be a field in a JSON answer. It is decided before the model by the evidence gate, and after it by the citation check.
2. **A valid pointer is not proof.** The API guarantees that a citation points to a passage it was given. It does not guarantee that the passage supports the claim. The [evaluation](08-evaluation.md) measures that separately.

### Three chances to refuse

1. **Nothing to read.** The search returns no passage this reader may open. The model is not called.
2. **The model finds no answer.** It is told to write `NO ANSWER` when the passages do not hold one.
3. **Nothing has a source.** Text without a citation is dropped. If nothing is left, that is a refusal.

The score of the re-ranker does not refuse, because phase 3 showed that [it does not work well enough](08-evaluation.md#when-to-refuse). A refusal shows the three nearest passages, all of which the reader may open.

**What this loses.** A remark such as "the documents do not say who pays" has no source, so it is dropped as well. So an answer to half a question does not say that the other half is missing. [Research](#several-searches-for-one-question) does.

```mermaid
stateDiagram-v2
  [*] --> Searching
  Searching --> Refused: no readable passage matches
  Searching --> Writing: passages found
  Searching --> Quoted: monthly limit reached
  Writing --> Refused: model finds no answer
  Writing --> Refused: answer has no valid citation
  Writing --> Answered: at least one cited claim
  Writing --> Quoted: model unavailable
  Writing --> Stopped: reader leaves
  Stopped --> [*]
  Answered --> [*]
  Quoted --> [*]
  Refused --> [*]
```

### Claims, one at a time

A piece of the answer is passed on once the next one begins, or the answer ends well. So a reader never sees half a sentence, and an answer cut off in the middle does not pass for a whole one. If Claude fails before the first claim, the three best passages are quoted instead, word for word.

When the reader closes the page, the server notices within about a second and breaks off the call to Claude. What was used until then is counted.

Before each call, the most it can cost is set aside from the organisation's month. Afterwards the real cost takes its place. Two questions at the same moment therefore cannot both spend the last dollar. At the limit, passages are quoted.

## Several searches for one question

**Research** wraps the pipeline above. It does not replace it.

```mermaid
flowchart TB
  q([Hard question]) --> plan["<b>Plan</b><br/>two to four smaller questions"]
  plan --> step["<b>Step</b><br/>one ordinary search,<br/>same reader, same gate"]
  step --> found{"Found<br/>evidence?"}
  found -- no --> gap["Record a gap"]
  found -- yes --> claim["Keep the cited claims"]
  claim --> ref{"Refers to<br/>another clause?"}
  ref -- yes --> add["Add a step"]
  ref -- no --> more
  add --> more
  gap --> more{"Steps left,<br/>and under six?"}
  more -- yes --> step
  more -- no --> out([Claims by step, gaps listed])

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  classDef grey fill:#ece6e7,stroke:#6b5b60,color:#1d1316
  class plan,step,claim,add core
  class q,out mark
  class gap grey
```

| Rule | Reason |
| --- | --- |
| The planner sees the question, never document text | Text in a document cannot steer it |
| A plan has one to four questions, or it is thrown away | Cutting a longer plan would lose a part without a word |
| Without a usable plan, the question is divided at commas and "and" | Works without a model, and [reaches as much](08-evaluation.md#research) on our questions |
| Steps are plain questions | They go through the same permissions, gate and tests as any other |
| A passage behind a claim that says "clause 5" adds the step "Read clause 5", in the same version of the same document | Easy to explain and to test. Nothing else in a document can add a step |
| At most six steps | Cost and time have a ceiling |
| A planned step that finds nothing stays in the list as a gap | A partial answer must not look complete |
| A quoted step says so, and is neither found nor a gap | Without a model, nobody has checked whether the quote answers |
| What two steps find in the same words is shown once | The second time tells nothing new |
| Claims are not merged into one summary | A summary would add sentences without a source |

## One index for each organisation

Word statistics are shared information. If "charter" is rare at one customer and common at another, a shared index would let one customer's documents move the other's ranking. PostgreSQL's built-in ranking uses no statistics from other rows, so it is safe with shared tables. Any later BM25 extension must keep its statistics for each organisation, or it is not adopted.

## What the prototype does instead

The prototype runs in the browser, with a stand-in for each part.

| Stage | Prototype | Real system |
| --- | --- | --- |
| By meaning | Synonym groups and letter patterns | Embedding model |
| By words | BM25 | PostgreSQL full-text search |
| Merge | Reciprocal rank fusion | The same |
| Re-rank | Share of the question's words covered | Cross-encoder |
| Answer | Written by hand for seven questions, a quote for the rest | Claude with citations |
| Permissions | Filter before ranking | Row-level security, plus the same filter |
| Research plan | Written by hand for two questions. Others are split at commas and "and" | A model call that returns two to four questions |
| Follow-ups | Written by hand for eight. Others are joined to the earlier question | A short model call |
| Adding documents | Text and Markdown, in the browser tab | PDF, DOCX and Markdown |
