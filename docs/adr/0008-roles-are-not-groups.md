# ADR 8. Roles say what you can do, groups say what you can read

**Status:** accepted, built in phase 1

## Context

Many systems let an administrator see everything. Here that would make the administrator's account the easiest way to every restricted document.

## Decision

Keep the two apart. A role gives access to screens and actions. Only group membership or ownership gives access to text.

- The **administrator** decides who is in a group.
- The **document owner** decides which groups can open a document.
- Nobody can change their own access.
- One person cannot be both administrator and auditor.

So opening a document to someone new takes either its owner, or an administrator acting on another account. Both leave a log entry that the administrator cannot edit.

## Alternatives

| Option | For | Against |
| --- | --- | --- |
| Administrators read everything | Easy to support users | One stolen account opens everything |
| Administrators can "sign in as" a user | Shows exactly what the user sees | The same problem, and the log names the wrong person |
| **Access preview without text** | Answers "why can this person open that?" | Support cannot see the answer a user got |

## Consequences

- Two administrators working together can still give each other access. The log shows it, and the auditor is a third person.
- An organisation needs at least two administrators to be able to replace one. Losing the only one takes the platform operator, who can invite a new administrator but still cannot read.
- Support works from the log and the access preview, not from the user's screen.
