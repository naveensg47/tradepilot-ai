package ai.tradepilot.marketdata.live;

import ai.tradepilot.common.domain.Ticker;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link LatestPriceStore} in Redis: one string key per symbol ({@code tradepilot:ticker:BTCUSD})
 * holding the ticker as JSON, with a time-to-live so an abandoned price disappears on its own.
 *
 * <p>JSON rather than a Redis hash keeps the value readable in {@code redis-cli} and lets the whole
 * snapshot be replaced atomically with one {@code SET ... PX}.
 */
@Repository
@ConditionalOnLivePricesEnabled
public class RedisLatestPriceStore implements LatestPriceStore {

  /** Key prefix; namespaced so the shared Redis can hold other data later. */
  static final String KEY_PREFIX = "tradepilot:ticker:";

  private static final Logger log = LoggerFactory.getLogger(RedisLatestPriceStore.class);

  private final StringRedisTemplate redis;
  private final JsonMapper jsonMapper;
  private final Duration ttl;

  /**
   * Spring constructor: takes the expiry from the live price settings.
   *
   * @param redis Redis template with string keys and values
   * @param jsonMapper application JSON mapper
   * @param properties live price settings ({@code cache-ttl})
   */
  @Autowired
  public RedisLatestPriceStore(
      StringRedisTemplate redis, JsonMapper jsonMapper, LivePriceProperties properties) {
    this(redis, jsonMapper, properties.cacheTtl());
  }

  /**
   * Explicit constructor, used by tests.
   *
   * @param redis Redis template with string keys and values
   * @param jsonMapper application JSON mapper
   * @param ttl expiry applied on every write
   */
  public RedisLatestPriceStore(StringRedisTemplate redis, JsonMapper jsonMapper, Duration ttl) {
    this.redis = redis;
    this.jsonMapper = jsonMapper;
    this.ttl = ttl;
  }

  /** {@inheritDoc} */
  @Override
  public void save(Ticker ticker) {
    redis.opsForValue().set(key(ticker.symbol()), jsonMapper.writeValueAsString(ticker), ttl);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Ticker> find(String symbol) {
    return Optional.ofNullable(redis.opsForValue().get(key(symbol))).map(this::read);
  }

  /** {@inheritDoc} Uses a single {@code MGET}. */
  @Override
  public List<Ticker> findAll(Collection<String> symbols) {
    if (symbols.isEmpty()) {
      return List.of();
    }
    List<String> values = redis.opsForValue().multiGet(symbols.stream().map(this::key).toList());
    if (values == null) {
      return List.of();
    }
    return values.stream()
        .filter(Objects::nonNull)
        .map(this::read)
        .filter(Objects::nonNull)
        .toList();
  }

  /** Builds the Redis key of a symbol. */
  private String key(String symbol) {
    return KEY_PREFIX + symbol;
  }

  /** Parses a cached value; an unreadable entry (for example after a format change) is skipped. */
  private Ticker read(String json) {
    try {
      return jsonMapper.readValue(json, Ticker.class);
    } catch (JacksonException e) {
      log.warn("Skipping unreadable cached ticker: {}", e.getOriginalMessage());
      return null;
    }
  }
}
