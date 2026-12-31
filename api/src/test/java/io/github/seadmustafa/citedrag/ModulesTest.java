package io.github.seadmustafa.citedrag;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModulesTest {
  /** Fails when a module uses another one that its package-info does not allow, or reaches into its internals. */
  @Test
  void modulesOnlyUseWhatTheyMay() { ApplicationModules.of(CitedRagApplication.class).verify(); }
}
