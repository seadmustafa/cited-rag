package io.github.seadmustafa.citedrag.models;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * e5-small-v2 in this process. Document text never leaves the server to be indexed.
 *
 * <p>Spring AI has a class for local models too, but it fetches a second engine from the internet when it
 * starts, only to average the result. That is a few lines here, so this implements the same interface.
 *
 * <p>The model was trained with "passage: " in front of documents and "query: " in front of questions.
 */
@Component
public class LocalEmbedding implements EmbeddingModel {
  public static final String NAME = "e5-small-v2";
  public static final int DIMENSIONS = 384;
  private static final int BATCH = 16;

  private final OrtEnvironment environment = OrtEnvironment.getEnvironment();
  private final OrtSession session;
  private final HuggingFaceTokenizer tokenizer;
  private final HuggingFaceTokenizer counter;

  public LocalEmbedding() throws IOException, OrtException {
    try (var options = new OrtSession.SessionOptions()) {
      // Half of the computer. Questions are answered by the same process.
      options.setIntraOpNumThreads(Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
      session = environment.createSession(new ClassPathResource("e5-small-v2.onnx").getContentAsByteArray(), options);
    }
    tokenizer = tokenizer(Map.of("padding", "true", "truncation", "true", "maxLength", "512", "modelMaxLength", "512"));
    counter = tokenizer(Map.of("padding", "false", "truncation", "false"));
  }

  private static HuggingFaceTokenizer tokenizer(Map<String, String> options) throws IOException {
    try (var file = new ClassPathResource("e5-small-v2-tokenizer.json").getInputStream()) { return HuggingFaceTokenizer.newInstance(file, options); }
  }

  /** Without the two that mark the start and the end. */
  public int tokens(String text) { return text.isEmpty() ? 0 : counter.encode(text, false, false).getIds().length; }

  /** What a question is compared with. */
  public float[] question(String text) { return embed(List.of("query: " + text)).getFirst(); }
  public List<float[]> passages(List<String> texts) { return embed(texts.stream().map(t -> "passage: " + t).toList()); }

  @Override
  public List<float[]> embed(List<String> texts) {
    // Texts of similar length together, because a batch is as long as its longest text.
    var order = IntStream.range(0, texts.size()).boxed().sorted(Comparator.comparingInt(i -> texts.get(i).length())).toList();
    var result = new float[texts.size()][];
    for (int from = 0; from < order.size(); from += BATCH) {
      var some = order.subList(from, Math.min(from + BATCH, order.size()));
      var vectors = run(some.stream().map(texts::get).toList());
      for (int i = 0; i < some.size(); i++) result[some.get(i)] = vectors[i];
    }
    return List.of(result);
  }

  private float[][] run(List<String> texts) {
    var encoded = tokenizer.batchEncode(texts);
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
      var letters = (float[][][]) output.get("last_hidden_state").orElseThrow().getValue();
      var vectors = new float[encoded.length][];
      for (int i = 0; i < vectors.length; i++) vectors[i] = average(letters[i], mask[i]);
      return vectors;
    } catch (OrtException e) { throw new IllegalStateException("The embedding model failed", e); }
  }

  /** The mean of all real tokens, with length 1. */
  private static float[] average(float[][] tokens, long[] mask) {
    var sum = new float[DIMENSIONS];
    for (int t = 0; t < tokens.length; t++) if (mask[t] == 1) for (int d = 0; d < DIMENSIONS; d++) sum[d] += tokens[t][d];
    double length = 0;
    for (var v : sum) length += (double) v * v;
    for (int d = 0; d < DIMENSIONS; d++) sum[d] = (float) (sum[d] / Math.sqrt(length));
    return sum;
  }

  @Override
  public EmbeddingResponse call(EmbeddingRequest request) {
    var vectors = embed(request.getInstructions());
    var all = new ArrayList<Embedding>();
    for (int i = 0; i < vectors.size(); i++) all.add(new Embedding(vectors.get(i), i));
    return new EmbeddingResponse(all);
  }
  @Override
  public float[] embed(Document document) { return passages(List.of(String.valueOf(document.getText()))).getFirst(); }
  @Override
  public int dimensions() { return DIMENSIONS; }

  @PreDestroy
  public void close() throws OrtException {
    session.close();
    tokenizer.close();
    counter.close();
  }
}
