package io.github.seadmustafa.citedrag.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The rules of the prototype's access.test.ts, without a database. */
class RulesTest {
  static final UUID HALDEN = UUID.randomUUID(), BRYGGA = UUID.randomUUID(), INES = UUID.randomUUID();
  static final Actor mira = actor(HALDEN, Role.ADMIN), tomas = actor(HALDEN, Role.OWNER), ines = new Actor(INES, HALDEN, Set.of());
  static final Actor jonas = actor(HALDEN, Role.AUDITOR), sami = actor(null, Role.OPERATOR);

  static Actor actor(UUID org, Role... roles) { return new Actor(UUID.randomUUID(), org, Set.of(roles)); }
  static Command role(UUID person, Set<Role> held, Role role, boolean on) { return new Command.SetRole(person, HALDEN, held, role, on); }

  static Stream<Arguments> refused() {
    return Stream.of(
      Arguments.of("an administrator adding themselves to a group", mira, new Command.SetGroup(mira.id(), HALDEN, HALDEN), "your own access"),
      Arguments.of("an administrator giving themselves a role", mira, role(mira.id(), Set.of(Role.ADMIN), Role.OWNER, true), "your own access"),
      Arguments.of("an administrator suspending themselves", mira, new Command.SetActive(mira.id(), HALDEN), "your own access"),
      Arguments.of("an administrator opening a document", mira, new Command.SetGrant(tomas.id(), HALDEN, HALDEN), "Only the owner"),
      Arguments.of("an owner opening somebody else’s document", tomas, new Command.SetGrant(INES, HALDEN, HALDEN), "Only the owner"),
      Arguments.of("somebody who lost the owner role", ines, new Command.SetGrant(INES, HALDEN, HALDEN), "Only the owner"),
      Arguments.of("a reader changing people", ines, new Command.SetGroup(tomas.id(), HALDEN, HALDEN), "Only an administrator"),
      Arguments.of("an auditor changing people", jonas, new Command.SetActive(INES, HALDEN), "Only an administrator"),
      Arguments.of("the operator changing people", sami, new Command.SetActive(INES, HALDEN), "Only an administrator"),
      Arguments.of("one person as auditor and administrator", mira, role(INES, Set.of(Role.AUDITOR), Role.ADMIN, true), "both"),
      Arguments.of("one person as administrator and auditor", mira, role(INES, Set.of(Role.ADMIN), Role.AUDITOR, true), "both"),
      Arguments.of("an administrator making an operator", mira, role(INES, Set.of(), Role.OPERATOR, true), "operator role"),
      Arguments.of("a person of another organisation", mira, new Command.SetGroup(INES, BRYGGA, BRYGGA), "This person"),
      Arguments.of("a group of another organisation", mira, new Command.SetGroup(INES, HALDEN, BRYGGA), "This group"),
      Arguments.of("opening a document to another organisation", tomas, new Command.SetGrant(tomas.id(), HALDEN, BRYGGA), "This group"),
      Arguments.of("a reader adding a document", ines, new Command.Publish(null), "Only document owners"),
      Arguments.of("an administrator adding a document", mira, new Command.Publish(null), "Only document owners"),
      Arguments.of("an owner replacing somebody else’s document", tomas, new Command.Publish(INES), "Only the owner"),
      Arguments.of("an owner deleting somebody else’s document", tomas, new Command.Delete(INES), "Only the owner"),
      Arguments.of("an administrator deleting a document", mira, new Command.Delete(tomas.id()), "Only the owner"),
      Arguments.of("deleting after losing the owner role", ines, new Command.Delete(INES), "Only the owner"),
      Arguments.of("an administrator changing an organisation", mira, new Command.ChangeOrganisation(), "Only the platform operator"));
  }

  @ParameterizedTest(name = "refuses {0}")
  @MethodSource
  void refused(String what, Actor actor, Command command, String reason) { assertThat(Rules.refusal(actor, command)).get().asString().contains(reason); }

  static Stream<Arguments> allowed() {
    return Stream.of(
      Arguments.of("an administrator changing somebody’s groups", mira, new Command.SetGroup(INES, HALDEN, HALDEN)),
      Arguments.of("an administrator giving a role", mira, role(INES, Set.of(Role.OWNER), Role.AUDITOR, true)),
      Arguments.of("an administrator suspending somebody", mira, new Command.SetActive(INES, HALDEN)),
      Arguments.of("an owner opening their document", tomas, new Command.SetGrant(tomas.id(), HALDEN, HALDEN)),
      Arguments.of("an owner adding a document", tomas, new Command.Publish(null)),
      Arguments.of("an owner replacing their document", tomas, new Command.Publish(tomas.id())),
      Arguments.of("an owner deleting their document", tomas, new Command.Delete(tomas.id())),
      Arguments.of("the operator changing an organisation", sami, new Command.ChangeOrganisation()));
  }

  @ParameterizedTest(name = "allows {0}")
  @MethodSource
  void allowed(String what, Actor actor, Command command) { assertThat(Rules.refusal(actor, command)).isEmpty(); }
}
