package io.github.seadmustafa.citedrag.web;

import io.github.seadmustafa.citedrag.access.Documents;
import io.github.seadmustafa.citedrag.access.People;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class ReaderController {
  record Grants(@NotNull Set<@NotNull UUID> groupIds) {}

  private final People people;
  private final Documents documents;

  ReaderController(People people, Documents documents) {
    this.people = people;
    this.documents = documents;
  }

  @GetMapping("/me")
  People.Me me() { return people.me(); }

  @GetMapping("/documents")
  List<Documents.Document> documents() { return documents.readable(); }

  @PutMapping("/documents/{id}/grants")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void replaceGrants(@PathVariable UUID id, @Valid @RequestBody Grants grants) { documents.replaceGrants(id, grants.groupIds()); }
}
