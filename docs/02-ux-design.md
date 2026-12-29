# 2. UX design

The prototype in [`web/`](../web) is the reference for this page. Run it and compare.

## The idea

**One highlighter stroke, from the claim to its source.** The yellow starts behind the sentence in the answer, crosses the gap between two sheets of paper, and ends behind the passage it came from. It is the product's promise drawn as one shape.

![An answer on the left, joined by a yellow band to the highlighted passage on the source page](images/reading.png)

Everything else supports that shape. The table is dark red book cloth, so white pages stand out. Yellow means "this is the evidence" and is kept for that, for the current step and for the main action.

## Screens

```mermaid
flowchart LR
  L["<b>Documents</b><br/>Pages on the table,<br/>question field"]
  P["<b>Page viewer</b><br/>One page, full size"]
  S["<b>Search</b><br/>Same table, pages light up"]
  R["<b>Reading</b><br/>Answer and source side by side"]
  N["<b>No answer</b><br/>Closest pages, in grey"]
  Q["<b>Quality</b><br/>Test questions and gate"]

  L -- open a page --> P
  P -- close --> L
  L -- ask --> S
  S -- evidence found --> R
  S -- not enough evidence --> N
  R -- ask again --> S
  N -- ask again --> S
  Q -- ask a test question --> S
  L <--> Q

  classDef dark fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  classDef plain fill:#fff,stroke:#64182a,color:#1d1316
  class L,S dark
  class R mark
  class P,N,Q plain
```

### Documents

![Document pages spread on a dark red table, some lying face down](images/library.png)

The pages are the real pages, scaled down, so each document keeps its own look: a contract, a typed report, a manual. Restricted pages lie face down. That is a view for the demo only. A real reader is never told that restricted pages exist.

### Search

![Search in progress: passages marked in pink and yellow on the pages](images/search.png)

The search plays out on the same table. Pink marks what search by meaning found, blue what search by words found, and yellow what both found. Then the kept pages rise and take a rank number. The ranks come from the search engine; the animation only shows them.

### No answer

![The refusal screen with the closest pages listed and a grey passage](images/refusal.png)

A refusal is a normal result, not an error. It uses grey instead of yellow, because nothing here is evidence. The closest pages are listed so the reader can judge for themselves.

### Quality

![A grid of test questions by search method, with the rank of the right passage](images/quality.png)

Each square is one test question. The number is the position of the right passage. The grid shows where a method fails, which an average hides.

## Motion

Each movement answers a question the reader has. If it answers none, it is not there.

| Movement | Question it answers | Duration |
| --- | --- | --- |
| Pages are dealt onto the table | What does the system know? | 600 ms, 45 ms apart |
| A page turns face down | What can this reader not open? | 700 ms |
| Ink spreads over passages | What did each search find? | 500 ms |
| Kept pages rise and take a number | What was chosen, in what order? | 550 ms |
| A page flies from the table to the reading view | Where did this source come from? | 720 ms |
| The stroke runs from claim to passage | Which words support this sentence? | About 1 second in three parts |
| Ranking lines draw from left to right | How did a passage move up or down? | 1 second |

```mermaid
sequenceDiagram
  autonumber
  participant C as Claim
  participant G as Gap
  participant P as Source page
  Note over C,P: The reader selects a claim
  C->>C: Fill yellow, left to right (0 to 380 ms)
  C->>G: Hand over at the edge
  G->>G: Band crosses (260 to 680 ms)
  G->>P: Hand over at the edge
  P->>P: Passage fills (600 to 1020 ms)
  Note over G: From here the band follows every scroll and resize
```

Rules:

- One easing curve for things that settle: `cubic-bezier(.2, .85, .25, 1)`.
- The search can be skipped at any time.
- With reduced motion set on the device, the search shows its result at once.
- No animation library. CSS and the Web Animations API cover all of it.

## Design tokens

| Token | Value | Use |
| --- | --- | --- |
| `--cloth` | `#64182a` | The table |
| `--cloth-deep` | `#4c0f1e` | Top bar |
| `--paper` | `#ffffff` | Answer and pages |
| `--ink` | `#1d1316` | Text on paper |
| `--marker` | `#ffe03a` | Evidence, the current step, the main action |
| `--meaning` | `#ff9fc4` | Found by meaning, during search only |
| `--words` | `#8edcff` | Found by words, during search only |

| Typeface | Use |
| --- | --- |
| Schibsted Grotesk | Interface and headings. Drawn for a Norwegian news group, which suits a Nordic ferry company |
| Literata | Answers and contracts. Made for long reading on screens |
| Archivo, Courier Prime | Inside the manual and the incident report only |

## Every state is designed

| State | What the reader sees |
| --- | --- |
| First visit | The full table, with six questions to try |
| Searching | Five steps with counts, and a way to skip |
| Written answer | Claims, each with its source |
| Quoted answer | The best passage word for word, labelled as a quote |
| Refusal with near misses | Up to three closest pages, in grey |
| Refusal with nothing close | One sentence, no page |
| Planted instruction | A dashed note under the answer and on the page |
| Reader changed | The same question is asked again with the new permissions |
| Connection lost *(phase 5)* | Claims already received stay, with a retry |
| Model unavailable *(phase 5)* | The best passages, quoted, with a note |

## Accessibility

- Everything works from the keyboard: `/` moves to the question field, the arrow keys move between claims and turn pages, `Esc` closes a page.
- Colour is never the only signal. The active claim is also exposed as pressed, ranks have numbers, missed cells are empty.
- Search progress is announced through a live region.
- On narrow screens the source page sits under the answer. The stroke is hidden there, and both ends stay highlighted.

The prototype has not had a screen-reader test yet. It is planned in phase 6.
