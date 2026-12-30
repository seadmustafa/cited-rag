# Documentation

Start with the brief, then follow your interest.

| Page | Answers | Diagrams |
| --- | --- | --- |
| [1. Product brief](01-product-brief.md) | What is it, for whom, and what is out of scope? | |
| [2. UX design](02-ux-design.md) | How does it look and move, and why? | Screens by role, arriving, stroke timing |
| [3. Architecture](03-architecture.md) | What are the parts, and how do they work together? | Context, containers, modules, sign-in, invitation, question, research, access change, deployment |
| [4. Data model](04-data-model.md) | What is stored, and who can read it? | Entity relationships |
| [5. RAG pipeline](05-rag-pipeline.md) | How does a file become a cited answer? | Ingestion, follow-ups, retrieval, refusals, research |
| [6. API](06-api.md) | What do the client and server say to each other? | Event order |
| [7. Security](07-security.md) | Who can do what, what can go wrong, and what stops it? | Trust boundaries, separation of duties, permission check |
| [8. Evaluation](08-evaluation.md) | How do we know it works? | Metrics by stage, review loop, CI gate |
| [9. Delivery plan](09-delivery-plan.md) | What gets built, in what order? | Phases, milestones, critical path |
| [Decisions](adr/README.md) | Why this way and not another? | |

**In a hurry?** Read the [phases](09-delivery-plan.md#phases) and [one question, end to end](03-architecture.md#one-question-end-to-end).

Diagrams are written in Mermaid, which GitHub draws, so they can be reviewed in a pull request like code.
