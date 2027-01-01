package io.github.seadmustafa.citedrag.usage;

import io.github.seadmustafa.citedrag.access.Access;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Every call to a paid model is reserved here before and settled after. The organisation is the one of the signed-in person. */
@Component
@EnableConfigurationProperties(Budget.Prices.class)
public class Budget {
  /** Dollars for a million tokens. */
  @ConfigurationProperties("cited-rag.usage")
  record Prices(Map<String, Price> prices) {}
  record Price(BigDecimal input, BigDecimal output) {}

  public record Tokens(long input, long output) {}
  public record Reservation(UUID id, String model) {}

  private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

  private final Access access;
  private final JdbcClient db;
  private final Prices prices;

  Budget(Access access, JdbcClient db, Prices prices) {
    this.access = access;
    this.db = db;
    this.prices = prices;
  }

  public BigDecimal cost(String model, Tokens tokens) {
    var price = prices.prices().get(model);
    if (price == null) throw new IllegalStateException("There is no price for " + model + ". Add it under cited-rag.usage.prices.");
    return price.input().multiply(BigDecimal.valueOf(tokens.input())).add(price.output().multiply(BigDecimal.valueOf(tokens.output()))).divide(MILLION, 6, RoundingMode.UP);
  }

  /** Empty when the organisation could pass its monthly limit with this call. */
  public Optional<Reservation> reserve(String model, Tokens atMost) {
    var cost = cost(model, atMost);
    return access.withActor(_ -> db.sql("select usage_reserve(?)").param(cost).query(UUID.class).optional()).map(id -> new Reservation(id, model));
  }

  /** @return what it cost in dollars */
  public BigDecimal settle(Reservation reservation, Tokens used) {
    var cost = cost(reservation.model(), used);
    access.withActor(_ -> db.sql("select usage_settle(?, ?, ?, ?)").params(reservation.id(), cost, used.input(), used.output()).query().singleRow());
    return cost;
  }
}
