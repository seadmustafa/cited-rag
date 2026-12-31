package io.github.seadmustafa.citedrag.access;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

record Group(UUID id, UUID orgId, String name) {
  /** A group of another organisation is hidden by the database, so it looks like one that does not exist. */
  static Group find(JdbcClient db, UUID id) {
    return db.sql("select id, org_id, name from reader_group where id = ?").param(id).query(Group.class).optional().orElseThrow(NotFound::new);
  }
}
