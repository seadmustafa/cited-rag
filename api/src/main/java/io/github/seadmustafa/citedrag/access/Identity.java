package io.github.seadmustafa.citedrag.access;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.security.oauth2.jwt.Jwt;

/** What a checked token says. It says who someone is, not what they may do. */
record Identity(String subject, String email, String name, String org, List<String> roles) {

  static Identity of(Jwt token) {
    // An address nobody has confirmed must not be matched to an invitation.
    var email = Boolean.TRUE.equals(token.getClaimAsBoolean("email_verified")) ? token.getClaimAsString("email") : null;
    var name = token.getClaimAsString("name");
    return new Identity(token.getSubject(), email, name == null ? "" : name.strip(), organisation(token.getClaim("organization")), strings(token.getClaim("roles")));
  }

  /** A list of names, or an object with the names as keys. It depends on the mapper in Keycloak. */
  private static String organisation(Object claim) {
    var names = claim instanceof Map<?, ?> map ? strings(map.keySet()) : strings(claim);
    if (names.size() > 1) throw new Refused("This account belongs to more than one organisation.");
    return names.isEmpty() ? null : names.getFirst();
  }

  private static List<String> strings(Object claim) {
    return claim instanceof Collection<?> all ? all.stream().map(String::valueOf).toList() : List.of();
  }
}
