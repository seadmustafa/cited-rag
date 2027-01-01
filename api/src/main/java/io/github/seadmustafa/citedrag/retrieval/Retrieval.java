package io.github.seadmustafa.citedrag.retrieval;

import io.github.seadmustafa.citedrag.access.Access;
import io.github.seadmustafa.citedrag.models.LocalEmbedding;
import io.github.seadmustafa.citedrag.models.Reranker;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Two searches and their merge, in one statement. Then a slower model reads the best few again. The query does not mention permissions: it runs as the
 * reader, and row-level security takes away everything else before anything is ranked.
 */
@Component
@EnableConfigurationProperties(RetrievalSettings.class)
public class Retrieval {
  /*
   * "searchable" is every passage this reader may see, in the current version, without the ones that speak to a machine.
   * Without "materialized", PostgreSQL would read the question again for every passage.
   * The words of a question are joined with "or". With "and", most whole sentences find nothing.
   */
  private static final String SEARCH = """
    with question as materialized (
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
      select id, score, row_number() over (order by score desc, distance, id)::int as place from searchable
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

  private static final Logger log = LoggerFactory.getLogger(Retrieval.class);

  private final Access access;
  private final JdbcClient db;
  private final LocalEmbedding model;
  private final Reranker reranker;
  private final RetrievalSettings settings;

  Retrieval(Access access, JdbcClient db, LocalEmbedding model, Reranker reranker, RetrievalSettings settings) {
    this.access = access;
    this.db = db;
    this.model = model;
    this.reranker = reranker;
    this.settings = settings;
  }

  public RetrievalSettings settings() { return settings; }
  public Trace retrieve(String question) { return retrieve(question, settings); }

  public Trace retrieve(String question, RetrievalSettings with) {
    // Before the transaction, so that no connection waits for the model.
    var vector = Arrays.toString(model.question(question));
    var rows = access.withActor(_ -> db.sql(SEARCH).param("vector", vector).param("question", question).param("candidates", with.candidates())
      .param("meaningWeight", with.meaningWeight()).param("wordsWeight", with.wordsWeight()).param("fusion", with.fusion())
      .query((r, i) -> new Row(found(r, i),
        r.getObject("meaning_place", Integer.class), r.getDouble("meaning_score"), r.getObject("words_place", Integer.class), r.getDouble("words_score"), r.getDouble("merged_score"))).list());
    var merged = new ArrayList<Trace.Hit>();
    for (var row : rows) merged.add(new Trace.Hit(row.found().passageId(), merged.size() + 1, row.mergedScore()));
    var best = rerank(question, rows.stream().limit(with.rerank()).map(Row::found).toList());
    var reranked = new ArrayList<Trace.Hit>();
    for (var b : best) reranked.add(new Trace.Hit(b.found().passageId(), reranked.size() + 1, b.score()));
    return new Trace(places(rows, Row::meaningPlace, Row::meaningScore), places(rows, Row::wordsPlace, Row::wordsScore), List.copyOf(merged), List.copyOf(reranked),
      (best.isEmpty() ? rows.stream().map(Row::found) : best.stream().map(Scored::found)).limit(with.keep()).toList(), rows.stream().map(Row::found).toList(),
      best.isEmpty() ? null : best.getFirst().score());
  }

  /** What a passage means by "clause 5": the passages under that number in the same version of the same document. Each comes with its heading. */
  public List<Trace.Found> numbered(UUID passage, String number) {
    return access.withActor(_ -> db.sql("""
      select p.id, d.id as document_id, d.title, v.number as version, g.number as page, p.heading_path, p.body
      from passage f join page h on h.id = f.page_id join page g on g.version_id = h.version_id join passage p on p.page_id = g.id
      join document_version v on v.id = g.version_id join document d on d.id = v.document_id
      where f.id = ? and p.id <> f.id and not p.suspicious and p.heading_path ~ ? order by g.number, p.position limit ?
      """).params(passage, "(^| › )([A-Za-z]+ )?" + number.replace(".", "\\.") + "[.:)]?( |$)", settings.keep()).query(Retrieval::found).list());
  }

  private static Trace.Found found(java.sql.ResultSet r, int row) throws java.sql.SQLException {
    return new Trace.Found(r.getObject("id", UUID.class), r.getObject("document_id", UUID.class), r.getString("title"), r.getInt("version"), r.getInt("page"), r.getString("heading_path"), r.getString("body"));
  }

  private record Scored(Trace.Found found, double score) {}

  /** The connection is back in the pool by now. If the model fails, the merged order is still a good one. */
  private List<Scored> rerank(String question, List<Trace.Found> found) {
    try {
      var scores = reranker.scores(question, found.stream().map(f -> f.heading() + "\n" + f.text()).toList());
      var all = new ArrayList<Scored>();
      for (int i = 0; i < scores.length; i++) all.add(new Scored(found.get(i), scores[i]));
      all.sort(Comparator.comparingDouble(Scored::score).reversed());
      return all;
    } catch (RuntimeException e) {
      log.error("The re-ranker failed. The merged order is used", e);
      return List.of();
    }
  }

  private static List<Trace.Hit> places(List<Row> rows, Function<Row, Integer> place, Function<Row, Double> score) {
    return rows.stream().filter(r -> place.apply(r) != null).sorted(Comparator.comparing(place)).map(r -> new Trace.Hit(r.found().passageId(), place.apply(r), score.apply(r))).toList();
  }
}
