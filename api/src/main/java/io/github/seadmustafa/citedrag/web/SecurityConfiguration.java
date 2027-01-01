package io.github.seadmustafa.citedrag.web;

import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.HeaderWriterFilter;

@Configuration
class SecurityConfiguration {
  /**
   * Signature, issuer, audience and expiry are checked by Spring from the settings in application.yaml.
   * Roles are not read here: a role in a token could be out of date. See Access.
   */
  @Bean
  SecurityFilterChain api(HttpSecurity http) throws Exception {
    return http
      .authorizeHttpRequests(r -> r.requestMatchers("/actuator/health/**").permitAll().anyRequest().authenticated())
      .oauth2ResourceServer(o -> o.jwt(_ -> {}).authenticationEntryPoint(signInAgain()))
      .exceptionHandling(e -> e.authenticationEntryPoint(signInAgain()))
      .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
      // No cookie identifies anybody, so another site has nothing to misuse.
      .csrf(c -> c.disable())
      // At the start and not at the end. An answer is written by a thread of its own, and two threads that add headers at once break the connection.
      .headers(h -> h.withObjectPostProcessor(new ObjectPostProcessor<HeaderWriterFilter>() {
        @Override public <F extends HeaderWriterFilter> F postProcess(F filter) { filter.setShouldWriteHeadersEagerly(true); return filter; }
      }))
      .build();
  }

  private static AuthenticationEntryPoint signInAgain() {
    return (_, response, _) -> {
      response.setStatus(HttpStatus.UNAUTHORIZED.value());
      response.setHeader("WWW-Authenticate", "Bearer");
      response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
      response.getOutputStream().write("{\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"Sign in to continue.\"}".getBytes(StandardCharsets.UTF_8));
    };
  }
}
