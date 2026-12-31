package io.github.seadmustafa.citedrag.access;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/** What a person may do. None of these opens a document; only groups and ownership do. */
public enum Role {
  OWNER("document owner"), AUDITOR("auditor"), ADMIN("administrator"), OPERATOR("platform operator");

  final String title;

  Role(String title) { this.title = title; }

  /** As stored in the database and sent to clients. */
  @JsonValue
  public String code() { return name().toLowerCase(Locale.ROOT); }

  static Role of(String code) { return valueOf(code.toUpperCase(Locale.ROOT)); }
}
