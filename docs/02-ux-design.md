# 2. UX design

The demo in [`web/`](../web) shows every screen on this page. Asking, reading, history and comparing versions also run on the real API since phase 6. They share their components with the demo.

## The idea

**One highlighter stroke, from the claim to its source.** The yellow starts behind the sentence in the answer, crosses the gap between two sheets of paper, and ends behind the passage it came from. It is the product's promise drawn as one shape.

![An answer on the left, joined by a yellow band to the highlighted passage on the source page](images/reading.png)

Everything else supports that shape. The table is dark red book cloth, so white pages stand out. Yellow means "this is the evidence" and is kept for that, for the current step and for the main action.

## Screens

```mermaid
flowchart LR
  L["<b>Sign in</b><br/>or accept an invitation"] --> A
  subgraph reader["Everyone in an organisation"]
    A["<b>Ask</b><br/>pages on the table"] -- quick --> S["<b>Search</b><br/>pages light up"]
    A -- research --> T["<b>Steps</b><br/>several searches"]
    S --> R["<b>Reading</b><br/>answer beside its source"]
    T --> R
    S --> N["<b>No answer</b><br/>closest pages, in grey"]
    R -- follow-up --> S
    H["<b>History</b><br/>own questions and their pages"] -- ask again --> S
  end
  subgraph owner["Document owner"]
    D["<b>Documents</b><br/>versions and groups"]
    V["<b>Review</b><br/>refused and wrong"]
  end
  subgraph shared["Owner, auditor, administrator"]
    Q["<b>Quality</b><br/>tests and gate"]
  end
  subgraph admin["Administrator"]
    P["<b>People</b><br/>roles, groups, reasons"]
    C["<b>Settings</b><br/>search, model, cost"]
  end
  subgraph audit["Auditor, administrator"]
    G["<b>Log</b><br/>who, what, when"]
  end
  subgraph platform["Platform operator"]
    O["<b>Organisations</b><br/>limits and separation"]
  end
  N --> V
  R -- marked wrong --> V
  V -- new test --> Q
  Q -- gates --> C

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  classDef plain fill:#fff,stroke:#64182a,color:#1d1316
  class A,S,T,L core
  class R mark
  class N,D,V,Q,P,C,G,O,H plain
```

A person sees only the screens their roles allow. The menu has no locked entries, because a locked entry is a question the reader cannot answer.

### Sign in

![The sign-in form on the left. A yellow band runs from the e-mail field to a face-down page](images/signin.png)

Before we know who someone is, every page lies face down. The stroke runs from the field being filled in to one of those pages, and moves along with the focus. When the sign-in is accepted, the pages turn over.

In the running project these pages come from Keycloak. They are a theme, not a copy: the theme and the web app share one stylesheet and one script. The single-file prototype has no server, so it simulates the sign-in and says so.

![An invitation with the organisation's name, the e-mail and the person's name](images/invitation.png)

An invitation names the organisation and says what the person will be able to do. The e-mail cannot be changed, because the invitation belongs to it.

```mermaid
flowchart LR
  mail([Invitation e-mail]) --> join["<b>Join</b><br/>name and password"]
  start([Open the app]) --> mailf["<b>E-mail</b>"] --> pass["<b>Password</b>"]
  pass -- wrong --> pass
  pass -- forgotten --> reset["<b>Reset</b><br/>link by e-mail"] --> pass
  join --> who{"Known here,<br/>and active?"}
  pass --> who
  who -- yes --> table["<b>First screen<br/>for the role</b>"]
  who -- no --> stop["<b>One sentence</b><br/>why, and whom to ask"]

  classDef core fill:#64182a,stroke:#64182a,color:#fff
  classDef mark fill:#ffe03a,stroke:#1d1316,color:#1d1316
  classDef grey fill:#ece6e7,stroke:#6b5b60,color:#1d1316
  class mailf,pass,join,reset core
  class mail,start,table mark
  class stop grey
```

### Ask

![Document pages spread on a dark red table, some lying face down](images/library.png)

The pages are the real pages, scaled down, so each document keeps its own look: a contract, a typed report, a manual. Restricted pages lie face down. That is a view for the demo only. A real reader is never told that restricted pages exist.

### Search

![Search in progress: passages marked in pink and yellow on the pages](images/search.png)

The search plays out on the same table. Pink marks what search by meaning found, blue what search by words found, and yellow what both found. Then the kept pages rise and take a rank number. The ranks come from the search engine; the animation only shows them.

### Follow-up

![Three questions in a row, with the rewritten question under the last one](images/follow-up.png)

The questions of a conversation stand above the answer, tied by one line. Each can be opened again with its own sources. Under a follow-up the reader sees what was really searched for, and can search for their own words instead.

### No answer

![The refusal screen with the closest pages listed and a grey passage](images/refusal.png)

A refusal is a normal result, not an error. It uses grey instead of yellow, because nothing here is evidence. The closest pages are listed so the reader can judge for themselves.

### Quality

![A grid of test questions by search method, with the rank of the right passage](images/quality.png)

Each square is one test question. The number is the position of the right passage. The grid shows where a method fails, which an average hides.

### Research

![Three research steps, two done, while pages light up below](images/research.png)

The reader turns on **Research** for a question with several parts. Each step is an ordinary search and turns yellow when it finds something. New steps can appear: here a clause refers to another clause, so that clause is read too. A step that finds nothing stays in the answer as a gap.

### History

![A past question joined by a yellow band to a small copy of the page that answered it](images/history.png)

A past question keeps its stroke to the page. If the document has a new version, the page says so and offers the comparison. If the reader has lost access, the page lies face down. Deleting a question removes its text everywhere, while the log keeps the time and the pages.

### People

![Yellow bands lead from a person through groups to the documents they can open](images/people.png)

The stroke that joins a claim to its source also explains access. It runs from the person, through a group, to each document. Tick a group and the band is drawn. Untick it and the document closes. The administrator sees titles, never text. A control that is not allowed is disabled, and the reason is written out.

### Documents

![A document's pages joined by yellow bands to groups and to the people in them](images/documents.png)

The same map, read from the other end: from the document, through groups, to people. The owner ticks a group and sees at once who gets in. An administrator sees the same bands, but the pages lie face down.

![Two versions of a manual side by side, with changed passages joined by yellow](images/compare.png)

Two versions lie side by side and the marker joins the passages that changed. Removed words are struck through and new words are underlined. Unchanged passages shrink to their heading.

![A white panel asks whether to delete a document and lists the consequences](images/delete.png)

Deleting is the owner's decision, and it cannot be undone. So the consequences come first, counted: who loses the document, what happens to old answers, and which test questions go back to review. Then the pages drop off the table.

![Text typed on the left becomes a page with cuts between passages](images/writing.png)

A new document is cut into passages while it is being typed. Each dashed line is where one citation ends and the next begins. Text that reads like an instruction to an AI is striped before it is ever added.

### Review

![A refused question joined to the passage that answers it](images/review.png)

A refused question lies next to the passages that came closest. The owner draws the stroke the search did not: from the question to the right passage, or to "No document answers it". The question then drops into the row of tests. If the asker may not open that page, the test expects a refusal.

### Settings

![Test questions on both sides of a line at 20 percent, two of them on the wrong side](images/settings.png)

"Evidence threshold" is hard to explain in words, so it is drawn. Each mark is a test question, placed by the evidence found for it. The line decides who gets an answer. Drag it, and questions change sides. The ones on the wrong side are ringed, the title says what would go wrong, and Save is blocked. Below, the month fills up until the day the spending limit would be reached.

### Log

![A day of activity, one lane for each person, with one entry opened](images/log.png)

A day is a set of lanes, one for each person. Shape shows the kind of entry, so colour is never the only signal. The full list below can be searched and copied. The administrator gets the same lanes without the text of any question.

### Organisations

![Two organisations as separate groups of face-down pages, some of them lit](images/organisations.png)

The operator watches the separation check run. Pages light up where a search lands, always inside one organisation, and the title counts the ones that crossed. Every page lies face down, because the operator may not read any of them.

## Motion

Each movement answers a question the reader has. If it answers none, it is not there.

| Movement | Question it answers | Duration |
| --- | --- | --- |
| The stroke follows the focused field | Where am I in this form? | 450 ms |
| Face-down pages turn over after signing in | Am I in? | 700 ms |
| Pages are dealt onto the table | What does the system know? | 600 ms, 45 ms apart |
| A page turns face down | What can this reader not open? | 700 ms |
| Ink spreads over passages | What did each search find? | 500 ms |
| Kept pages rise and take a number | What was chosen, in what order? | 550 ms |
| A page flies from the table to the reading view | Where did this source come from? | 720 ms |
| The stroke runs from claim to passage | Which words support this sentence? | About 1 second in three parts |
| A menu marker slides, the screen turns | Where am I now? | 220 ms, short because the page cannot be clicked meanwhile |
| A preview page flies to the document's place | What did my text become? | 720 ms |
| Test questions change sides | What does this setting do? | 400 ms |
| A settled question drops into the tests | Where did it go? | 700 ms |
| The day plays from left to right | In what order did it happen? | 1.4 s |
| Pages light up search by search | Do organisations stay apart? | about 5 s, can be repeated |
| Bands run from a person to documents | Why can this person open that? | 450 ms in two parts |
| A past question is joined to its pages | What was that answer based on? | 450 ms |
| Changed passages are joined across versions | What is different? | 450 ms |
| A deleted document falls off the table | Is it gone? | About half a second |
| A research step fills yellow | Which part is answered? | 550 ms |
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
| Not signed in | Every page face down, and one field |
| Wrong password | The reason at the field, which has the focus again |
| Signed in, but not a member | One sentence, and a way to sign out |
| Session ended | The sign-in page |
| First visit | The full table, with questions to try |
| Searching | Five steps with counts, and a way to skip |
| Written answer | Claims, each with its source |
| Quoted answer | The best passage word for word, labelled as a quote |
| Refusal with near misses | Up to three closest pages, in grey |
| Refusal with nothing close | One sentence, no page |
| Planted instruction | A dashed note under the answer and on the page |
| Person changed | The same question is asked again with the new permissions |
| Research gap | The step, with "Not answered by the documents you can read" |
| Action not allowed | A disabled control and the reason in words |
| Past question, page replaced | The old version's number, and "See what changed" |
| Past question, no access any more | The page face down, with the reason |
| Past question, document deleted | The title and page number only |
| Failed file | What went wrong, and what the file needs |
| Suspended account or organisation | One sentence, all pages face down |
| No test questions yet | How to get the first ones |
| Over the spending limit *(phase 7)* | Quotes instead of written answers, with the reason |
| Connection lost | Claims already received stay, with a retry. Silence for 15 seconds counts as lost |
| Sign-in ended while reading | The page stays as it is, with a button to sign in again |
| A page that will not load | The reason on the sheet, and its passages as plain text |
| Model unavailable | The best passages, quoted, with a note |

## Accessibility

- Everything works from the keyboard: `/` moves to the question field, the arrow keys move between claims and turn pages, `Esc` closes a page.
- Colour is never the only signal. The active claim is also exposed as pressed, ranks have numbers, missed cells are empty.
- Search progress is announced through a live region.
- On narrow screens the source page sits under the answer. The stroke is hidden there, and both ends stay highlighted.

The prototype has not had a screen-reader test yet. It is planned in phase 8.
