package io.github.seadmustafa.citedrag.access;

import java.util.Set;
import java.util.UUID;

/** Something a person tries to change, with the facts that {@link Rules} needs to judge it. */
sealed interface Command {
  record SetGroup(UUID personId, UUID personOrg, UUID groupOrg) implements Command {}
  record SetRole(UUID personId, UUID personOrg, Set<Role> held, Role role, boolean on) implements Command {}
  record SetActive(UUID personId, UUID personOrg) implements Command {}
  record SetGrant(UUID ownerId, UUID documentOrg, UUID groupOrg) implements Command {}
  /** {@code ownerId} is null for a new document. */
  record Publish(UUID ownerId) implements Command {}
  record Delete(UUID ownerId) implements Command {}
  record ChangeOrganisation() implements Command {}
}
