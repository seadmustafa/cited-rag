package io.github.seadmustafa.citedrag.web;

import io.github.seadmustafa.citedrag.access.Access;
import io.github.seadmustafa.citedrag.access.Documents;
import io.github.seadmustafa.citedrag.access.Organisations;
import io.github.seadmustafa.citedrag.access.People;
import io.github.seadmustafa.citedrag.access.Refused;
import io.github.seadmustafa.citedrag.access.Role;
import io.github.seadmustafa.citedrag.audit.AuditLog;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.beans.PropertyEditorSupport;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** For administrators, auditors and the platform operator. */
@RestController
@RequestMapping("/api")
class ManagementController {
  enum Status { @JsonProperty("active") ACTIVE, @JsonProperty("suspended") SUSPENDED }
  record PersonChange(Set<@NotNull Role> roles, Set<@NotNull UUID> groupIds, Status status) {
    @AssertTrue(message = "Say what should change") boolean isSomething() { return roles != null || groupIds != null || status != null; }
  }
  record OrganisationChange(Boolean active, @Min(0) @Digits(integer = 8, fraction = 2) BigDecimal monthlyLimit) {
    @AssertTrue(message = "Say what should change") boolean isSomething() { return active != null || monthlyLimit != null; }
  }

  /** Lets an address say kind=access, the way the contract and the answers spell it. */
  @InitBinder
  void spelling(WebDataBinder binder) {
    binder.registerCustomEditor(AuditLog.Kind.class, new PropertyEditorSupport() {
      @Override public void setAsText(String text) { setValue(AuditLog.Kind.valueOf(text.toUpperCase(Locale.ROOT))); }
    });
  }

  private final Access access;
  private final People people;
  private final Documents documents;
  private final Organisations organisations;
  private final AuditLog log;

  ManagementController(Access access, People people, Documents documents, Organisations organisations, AuditLog log) {
    this.access = access;
    this.people = people;
    this.documents = documents;
    this.organisations = organisations;
    this.log = log;
  }

  @GetMapping("/admin/people")
  List<People.Person> people() { return people.all(); }

  @PatchMapping("/admin/people/{id}")
  People.Person changePerson(@PathVariable UUID id, @Valid @RequestBody PersonChange change) {
    return people.change(id, new People.Change(change.roles(), change.groupIds(), change.status() == null ? null : change.status() == Status.ACTIVE));
  }

  @GetMapping("/admin/documents")
  List<Documents.Status> documents() { return documents.all(); }

  @GetMapping("/audit")
  List<AuditLog.Entry> log(@RequestParam(required = false) Instant before, @RequestParam(required = false) AuditLog.Kind kind,
                           @RequestParam(defaultValue = "100") @Min(1) @Max(500) int limit) {
    return access.withActor(actor -> {
      if (!actor.has(Role.AUDITOR) && !actor.has(Role.ADMIN) && !actor.has(Role.OPERATOR)) throw new Refused("Only auditors and administrators can read the log.");
      return log.visible(before, kind, limit);
    });
  }

  @GetMapping("/platform/organisations")
  List<Organisations.Organisation> organisations() { return organisations.all(); }

  @PatchMapping("/platform/organisations/{id}")
  Organisations.Organisation changeOrganisation(@PathVariable UUID id, @Valid @RequestBody OrganisationChange change) {
    return organisations.change(id, change.active(), change.monthlyLimit());
  }
}
