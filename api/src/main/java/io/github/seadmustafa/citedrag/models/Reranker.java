package io.github.seadmustafa.citedrag.models;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.djl.util.PairList;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * ms-marco-MiniLM-L6-v2 in this process. It reads the question and a passage together, which is more
 * exact than comparing two vectors, and slower. So it sees only the best few. The file is fetched by the
 * build, in a fixed version with a checksum. See docs/adr/0004-reranker-by-measurement.md.
 */
@Component
public class Reranker {
  private final OrtEnvironment environment = OrtEnvironment.getEnvironment();
  private final OrtSession session;
  private final HuggingFaceTokenizer tokenizer;

  Reranker() throws IOException, OrtException {
    try (var options = new OrtSession.SessionOptions()) {
      options.setIntraOpNumThreads(Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
      session = environment.createSession(new ClassPathResource("ms-marco-MiniLM-L6-v2.onnx").getContentAsByteArray(), options);
    }
    // Both models were made from the same BERT, so the words are divided in the same way.
    tokenizer = LocalEmbedding.tokenizer(Map.of("padding", "true", "truncation", "true", "maxLength", "512", "modelMaxLength", "512"));
  }

  /** One score for each passage, in their order. Higher is better. About -11 means "nothing to do with it". */
  public float[] scores(String question, List<String> passages) {
    if (passages.isEmpty()) return new float[0];
    var pairs = new PairList<String, String>();
    for (var passage : passages) pairs.add(question, passage);
    var encoded = tokenizer.batchEncode(pairs);
    var ids = new long[encoded.length][];
    var mask = new long[encoded.length][];
    var types = new long[encoded.length][];
    for (int i = 0; i < encoded.length; i++) {
      ids[i] = encoded[i].getIds();
      mask[i] = encoded[i].getAttentionMask();
      types[i] = encoded[i].getTypeIds();
    }
    try (var a = OnnxTensor.createTensor(environment, ids); var b = OnnxTensor.createTensor(environment, mask); var c = OnnxTensor.createTensor(environment, types);
         var output = session.run(Map.of("input_ids", a, "attention_mask", b, "token_type_ids", c))) {
      var logits = (float[][]) output.get("logits").orElseThrow().getValue();
      var scores = new float[logits.length];
      for (int i = 0; i < scores.length; i++) scores[i] = logits[i][0];
      return scores;
    } catch (OrtException e) { throw new IllegalStateException("The re-ranking model failed", e); }
  }

  @PreDestroy
  void close() throws OrtException {
    session.close();
    tokenizer.close();
  }
}
