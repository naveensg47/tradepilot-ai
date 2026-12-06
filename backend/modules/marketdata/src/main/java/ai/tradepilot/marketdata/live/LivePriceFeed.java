package ai.tradepilot.marketdata.live;

import ai.tradepilot.common.exchange.MarketDataStream;
import java.util.LinkedHashSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Starts the exchange stream when the application is ready and stops it on shutdown. Using {@link
 * SmartLifecycle} (rather than starting in a constructor) means no network traffic happens until
 * every bean exists, and the socket is closed cleanly before the context goes away.
 */
@Component
@ConditionalOnLivePricesEnabled
public class LivePriceFeed implements SmartLifecycle {

  private static final Logger log = LoggerFactory.getLogger(LivePriceFeed.class);

  private final MarketDataStream stream;
  private final LivePriceService service;
  private volatile boolean running;

  /**
   * @param stream exchange stream
   * @param service receives the ticks
   */
  public LivePriceFeed(MarketDataStream stream, LivePriceService service) {
    this.stream = stream;
    this.service = service;
  }

  /**
   * Seeds prices over REST on a background virtual thread (so a slow exchange cannot delay
   * startup), then starts the stream.
   */
  @Override
  public void start() {
    log.info("Starting live price feed from {} for {}", stream.exchangeId(), service.symbols());
    Thread.ofVirtual().name("price-seed").start(service::seedFromRest);
    stream.start(new LinkedHashSet<>(service.symbols()), service);
    running = true;
  }

  /** Stops the stream. */
  @Override
  public void stop() {
    stream.stop();
    running = false;
  }

  /** {@inheritDoc} */
  @Override
  public boolean isRunning() {
    return running;
  }
}
