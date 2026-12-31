package io.github.seadmustafa.citedrag.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.seadmustafa.citedrag.Harbour;
import io.github.seadmustafa.citedrag.access.Access;
import io.github.seadmustafa.citedrag.models.LocalEmbedding;
import io.github.seadmustafa.citedrag.models.Reranker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class RerankerFailureTest extends Harbour {
  @Autowired Access access;
  @Autowired LocalEmbedding model;
  @Autowired RetrievalSettings settings;
  @Autowired JwtDecoder tokens;

  @AfterEach void signOut() { SecurityContextHolder.clearContext(); }

  @Test
  void theMergedOrderIsUsed() {
    var broken = mock(Reranker.class);
    when(broken.scores(any(), any())).thenThrow(new IllegalStateException("broken"));
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(tokens.decode(token("ines"))));
    var trace = new Retrieval(access, db, model, broken, settings).retrieve("What does the handbook say?");
    assertThat(trace.reranked()).isEmpty();
    assertThat(trace.evidence()).isNull();
    assertThat(trace.kept()).isNotEmpty().extracting(Trace.Found::passageId).containsExactlyElementsOf(trace.merged().stream().limit(settings.keep()).map(Trace.Hit::passageId).toList());
  }
}
