package ai.tradepilot.marketdata.live;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Ticker;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.json.JsonMapper;

/**
 * Integration test of {@link RedisLatestPriceStore} against a real Redis in Docker (same image as
 * docker-compose.yml). Skipped automatically when Docker is not available.
 */
@Testcontainers(disabledWithoutDocker = true)
class RedisLatestPriceStoreIT {

  @Container
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);

  private static LettuceConnectionFactory connectionFactory;
  private static StringRedisTemplate redis;
  private RedisLatestPriceStore store;

  @BeforeAll
  static void connect() {
    connectionFactory =
        new LettuceConnectionFactory(
            new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)));
    connectionFactory.afterPropertiesSet();
    connectionFactory.start();
    redis = new StringRedisTemplate(connectionFactory);
  }

  @AfterAll
  static void disconnect() {
    connectionFactory.destroy();
  }

  @BeforeEach
  void setUp() {
    redis.getRequiredConnectionFactory().getConnection().serverCommands().flushAll();
    store = new RedisLatestPriceStore(redis, JsonMapper.builder().build(), Duration.ofMinutes(5));
  }

  @Test
  void roundTripsATickerWithExactDecimals() {
    Ticker tick =
        new Ticker(
            "BTCUSD",
            new BigDecimal("67000.50"),
            new BigDecimal("67001.25"),
            null,
            new BigDecimal("67002"),
            new BigDecimal("1520.123456789"),
            Instant.parse("2026-12-05T12:00:00.123456Z"));

    store.save(tick);

    assertThat(store.find("BTCUSD")).contains(tick);
    assertThat(redis.getExpire(RedisLatestPriceStore.KEY_PREFIX + "BTCUSD")).isPositive();
  }

  @Test
  void latestWriteWinsAndMissingSymbolsAreSkipped() {
    store.save(ticker("BTCUSD", "1"));
    store.save(ticker("BTCUSD", "2"));
    store.save(ticker("XAUTUSD", "3"));

    assertThat(store.findAll(List.of("XAUTUSD", "SOLUSD", "BTCUSD")))
        .extracting(Ticker::lastPrice)
        .containsExactly(new BigDecimal("3"), new BigDecimal("2"));
    assertThat(store.find("SOLUSD")).isEmpty();
  }

  @Test
  void skipsUnreadableEntries() {
    redis.opsForValue().set(RedisLatestPriceStore.KEY_PREFIX + "BTCUSD", "{not json");

    assertThat(store.find("BTCUSD")).isEmpty();
  }

  private static Ticker ticker(String symbol, String price) {
    BigDecimal value = new BigDecimal(price);
    return new Ticker(symbol, value, value, value, value, value, Instant.EPOCH);
  }
}
