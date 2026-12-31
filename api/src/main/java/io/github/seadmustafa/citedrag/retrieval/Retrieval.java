package io.github.seadmustafa.citedrag.retrieval;

import io.github.seadmustafa.citedrag.access.Access;
import io.github.seadmustafa.citedrag.models.LocalEmbedding;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Two searches and their merge, in one statement. The query does not mention permissions: it runs as the
 * reader, and row-level security takes away everything else before anything is ranked.
 */
@Component
@EnableConfigurationProperties(RetrievalSettings.class)
public class Retrieval {
  /*
   * "searchable" is every passage this reader may see, in the current version, without the ones that speak to a machine.
   * The words of a question are joined with "or". With "and", most whole sentences find nothing.
   */
  private static final String SEARCH = """
    with question as (
      select cast(:vector as vector) as vector, replace(plainto_tsquery('english', :question)::text, '&', '|')::tsquery as words
    ), searchable as materialized (
      select p.id, p.embedding <=> q.vector as distance, case when p.words @@ q.words then ts_rank_cd(p.words, q.words) end as score
      from question q, document d
      join page g on g.version_id = d.current_version_id
      join passage p on p.page_id = g.id
      where d.archived_at is null and not p.suspicious
    ), meaning as (
      select id, distance, row_number() over (order by distance, id)::int as place from searchable
      where :meaningWeight > 0 order by place limit :candidates
    ), words as (
      select id, score, row_number() over (order by score desc, id)::int as place from searchable
      where score is not null and :wordsWeight > 0 order by place limit :candidates
    )
    select p.id, d.id as document_id, d.title, v.number as version, g.number as page, p.heading_path, p.body,
      m.place as meaning_place, 1 - m.distance as meaning_score, w.place as words_place, w.score as words_score,
      coalesce(:meaningWeight / (:fusion + m.place), 0) + coalesce(:wordsWeight / (:fusion + w.place), 0) as merged_score
    from meaning m full join words w using (id)
    join passage p using (id) join page g on g.id = p.page_id join document_version v on v.id = g.version_id join document d on d.id = v.document_id
    order by merged_score desc, m.distance, p.id
    """;

  private record Row(Trace.Found found, Integer meaningPlace, double meaningScore, Integer wordsPlace, double wordsScore, double mergedScore) {}

  private final Access access;
  private final JdbcClient db;
  private final LocalEmbedding model;
  private final RetrievalSettings settings;

  Retrieval(Access access, JdbcClient db, LocalEmbedding model, RetrievalSettings settings) {
    this.access = access;
    this.db = db;
    this.model = model;
    this.settings = settings;
  }

  public RetrievalSettings settings() { return settings; }
  public Trace retrieve(String question) { return retrieve(question, settings); }

  public Trace retrieve(String question, RetrievalSettings with) {
    // Before the transaction, so that no connection waits for the model.
    var vector = Arrays.toString(model.question(question));
    var rows = access.withActor(_ -> db.sql(SEARCH).param("vector", vector).param("question", question).param("candidates", with.candidates())
      .param("meaningWeight", with.meaningWeight()).param("wordsWeight", with.wordsWeight()).param("fusion", with.fusion())
      .query((r, _) -> new Row(new Trace.Found(r.getObject("id", UUID.class), r.getObject("document_id", UUID.class), r.getString("title"), r.getInt("version"), r.getInt("page"), r.getString("heading_path"), r.getString("body")),
        r.getObject("meaning_place", Integer.class), r.getDouble("meaning_score"), r.getObject("words_place", Integer.class), r.getDouble("words_score"), r.getDouble("merged_score"))).list());
    var merged = new java.util.ArrayList<Trace.Hit>();
    for (var row : rows) merged.add(new Trace.Hit(row.found().passageId(), merged.size() + 1, row.mergedScore()));
    return new Trace(places(rows, Row::meaningPlace, Row::meaningScore), places(rows, Row::wordsPlace, Row::wordsScore), List.copyOf(merged),
      rows.stream().limit(with.keep()).map(Row::found).toList());
  }

  private static List<Trace.Hit> places(List<Row> rows, Function<Row, Integer> place, Function<Row, Double> score) {
    return rows.stream().filter(r -> place.apply(r) != null).sorted(Comparator.comparing(place)).map(r -> new Trace.Hit(r.found().passageId(), place.apply(r), score.apply(r))).toList();
  }
}
