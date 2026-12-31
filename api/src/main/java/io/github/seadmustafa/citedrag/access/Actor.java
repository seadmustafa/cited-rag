package io.github.seadmustafa.citedrag.access;

import java.util.Set;
import java.util.UUID;

/** The signed-in person, as our own tables know them now. {@code orgId} is null for the platform operator. */
public record Actor(UUID id, UUID orgId, Set<Role> roles) {
  public boolean has(Role role) { return roles.contains(role); }
}
