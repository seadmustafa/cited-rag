package io.github.seadmustafa.citedrag.access;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Who may change what. Moved from the prototype's access.ts.
 * The policies in V2__permissions.sql repeat these rules, so a change that skips this class still fails.
 * This class exists to say why.
 */
final class Rules {
  private Rules() {}

  static void check(Actor actor, Command command) {
    refusal(actor, command).ifPresent(reason -> { throw new Refused(reason); });
  }

  /** Why it is not allowed. Empty when it is. */
  static Optional<String> refusal(Actor actor, Command command) {
    return Optional.ofNullable(switch (command) {
      case Command.SetGroup c -> {
        var person = person(actor, c.personId(), c.personOrg());
        yield person != null ? person : sameOrg(actor, c.groupOrg()) ? null : "This group belongs to another organisation.";
      }
      case Command.SetActive c -> person(actor, c.personId(), c.personOrg());
      case Command.SetRole c -> {
        var person = person(actor, c.personId(), c.personOrg());
        if (person != null) yield person;
        if (c.role() == Role.OPERATOR) yield "An organisation cannot give the operator role.";
        var clash = c.role() == Role.ADMIN && c.held().contains(Role.AUDITOR) || c.role() == Role.AUDITOR && c.held().contains(Role.ADMIN);
        yield c.on() && clash ? "One person cannot be both administrator and auditor." : null;
      }
      case Command.SetGrant c -> {
        if (!actor.has(Role.OWNER) || !actor.id().equals(c.ownerId())) yield "Only the owner of a document decides which groups can open it.";
        yield Objects.equals(c.groupOrg(), c.documentOrg()) ? null : "This group belongs to another organisation.";
      }
      case Command.Publish c -> !actor.has(Role.OWNER) ? "Only document owners can add documents."
        : c.ownerId() == null || actor.id().equals(c.ownerId()) ? null : "Only the owner can add a new version.";
      case Command.Delete c -> actor.has(Role.OWNER) && actor.id().equals(c.ownerId()) ? null : "Only the owner can delete a document.";
      case Command.ChangeOrganisation _ -> actor.has(Role.OPERATOR) ? null : "Only the platform operator manages organisations.";
    });
  }

  static void require(Actor actor, Role role, String reason) {
    if (!actor.has(role)) throw new Refused(reason);
  }

  private static String person(Actor actor, UUID personId, UUID personOrg) {
    if (!actor.has(Role.ADMIN)) return "Only an administrator can change people.";
    if (actor.id().equals(personId)) return "You cannot change your own access. Another administrator has to do it.";
    return sameOrg(actor, personOrg) ? null : "This person belongs to another organisation.";
  }

  private static boolean sameOrg(Actor actor, UUID org) { return actor.orgId() != null && actor.orgId().equals(org); }
}
