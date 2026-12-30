# ADR 9. Keycloak signs people in, the application decides what they may do

**Status:** accepted for sign-in in the browser. Token checks on the server come with phase 1

## Context

The application needs passwords, password resets, invitations, sessions and later company single sign-on. Writing these again adds risk and shows nothing new. But roles and groups here change often, and [a change must apply from the next question](../03-architecture.md#how-a-change-of-access-travels).

## Decision

[Keycloak](https://www.keycloak.org) is the identity provider, with one realm and its Organizations feature. The line between the two systems is fixed:

| Keycloak knows | The application knows |
| --- | --- |
| Who someone is, and their password | Their roles, groups and documents |
| Which organisation they belong to | Whether that organisation is active, and its limits |
| Whether an account is disabled | Whether a person is suspended |

Roles in the token count once, when a person arrives for the first time. After that the application's own record decides.

- The browser uses the authorization code flow with PKCE. It is a public client and holds no secret.
- Tokens stay in memory. Reloading the page goes through Keycloak's session, without a new password.
- The sign-in pages are a Keycloak theme that shares its stylesheet and script with the web app, so both look and move the same.

## Alternatives

| Option | For | Against |
| --- | --- | --- |
| Spring Security with our own password table | One system less to run | Resets, lockout, e-mail and single sign-on all to write and maintain |
| A hosted identity service | Nothing to run | An account is needed before `docker compose up` works |
| Keycloak, with roles and groups in the token | The server needs no lookup | A removed right lives on until the token expires, and the change is outside our log |
| **Keycloak for identity only** | Rights change at once, in the same transaction as the log | A person exists in two places, joined by an identifier |

## Consequences

- One more service to run, update and back up.
- An invitation touches both systems. The application writes its own record first. If Keycloak then fails, the invitation can be sent again.
- A link in an invitation cannot carry a PKCE challenge, which the web client requires. So a second client, `cited-rag-invite`, only carries people to the application. Nobody holds its secret, so its codes cannot be redeemed, and the application starts its own sign-in.
- Company single sign-on can be added in Keycloak for one organisation, without changing the application. It is not part of version 1.
