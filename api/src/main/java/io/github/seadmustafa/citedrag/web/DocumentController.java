package io.github.seadmustafa.citedrag.web;

import io.github.seadmustafa.citedrag.ingestion.Comparison;
import io.github.seadmustafa.citedrag.ingestion.Library;
import io.github.seadmustafa.citedrag.ingestion.Uploads;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class DocumentController {
  private final Uploads uploads;
  private final Library library;

  DocumentController(Uploads uploads, Library library) {
    this.uploads = uploads;
    this.library = library;
  }

  @PostMapping("/documents")
  @ResponseStatus(HttpStatus.ACCEPTED)
  Uploads.Progress upload(@RequestParam MultipartFile file, @RequestParam(required = false) String title,
                          @RequestParam(required = false) UUID documentId, @RequestParam(defaultValue = "") Set<UUID> groupIds) throws IOException {
    if (documentId == null && groupIds.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose at least one group that may open the document.");
    if (file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The file is empty.");
    if (title != null && title.length() > 200) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The title is longer than 200 letters.");
    return uploads.submit(String.valueOf(file.getOriginalFilename()), file.getBytes(), title, documentId, groupIds);
  }

  @GetMapping("/jobs/{id}")
  Uploads.Progress job(@PathVariable UUID id) { return uploads.progress(id); }

  @GetMapping("/documents/{id}/pages/{number}")
  Library.Page page(@PathVariable UUID id, @PathVariable int number, @RequestParam(required = false) Integer version) { return library.page(id, number, version); }

  @GetMapping("/documents/{id}/versions")
  List<Library.Version> versions(@PathVariable UUID id) { return library.versions(id); }

  @GetMapping("/documents/{id}/changes")
  List<Comparison.Change> changes(@PathVariable UUID id, @RequestParam int from, @RequestParam(required = false) Integer to) { return library.changes(id, from, to); }

  /** Always as a download. A browser must never run something out of a document on our address. */
  @GetMapping("/documents/{id}/file")
  ResponseEntity<byte[]> file(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean readingCopy, @RequestParam(required = false) Integer version) {
    var file = library.file(id, readingCopy, version);
    return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mediaType()))
      .header("Content-Disposition", ContentDisposition.attachment().filename(file.name(), StandardCharsets.UTF_8).build().toString()).body(file.content());
  }

  @GetMapping("/documents/{id}/impact")
  Library.Impact impact(@PathVariable UUID id) { return library.impact(id); }

  @DeleteMapping("/documents/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable UUID id) { library.delete(id); }
}
