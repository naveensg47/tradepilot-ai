package ai.tradepilot.workshop;

import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Runs strategy searches in the background, one at a time, for every account that offers them: when
 * the trader asks, once a week, and once after the first start, so the page is never empty. It uses
 * no AI and changes nothing in use; the best of what it finds joins the league.
 */
@Service
public class StrategyFinder implements DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(StrategyFinder.class);

  /** Least time between two stored progress lines. */
  private static final long PROGRESS_EVERY_MS = 1000;

  private final StrategyAccounts accounts;
  private final SearchStore store;
  private final League league;
  private final WorkshopSettings settings;
  private final Clock clock;
  private final AtomicBoolean running = new AtomicBoolean();
  private final ExecutorService executor =
      Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "strategy-finder");
        t.setDaemon(true);
        return t;
      });

  /**
   * @param accounts the accounts
   * @param store stored searches
   * @param league gets the best finds
   * @param settings whether the workshop works by itself
   * @param clock time source
   */
  public StrategyFinder(
      StrategyAccounts accounts,
      SearchStore store,
      League league,
      WorkshopSettings settings,
      Clock clock) {
    this.accounts = accounts;
    this.store = store;
    this.league = league;
    this.settings = settings;
    this.clock = clock;
  }

  /** After a start: closes interrupted searches and looks once where nothing was found yet. */
  @EventListener(ApplicationReadyEvent.class)
  public void begin() {
    store.failRunning(clock.instant());
    if (settings.enabled()) {
      accounts.all().stream()
          .filter(a -> a.searches() && store.newestDone(a.key()).isEmpty())
          .findFirst()
          .ifPresent(this::start);
    }
  }

  /** Once a week, when no market of these accounts trades. */
  @Scheduled(cron = "${tradepilot.workshop.search-cron:0 30 8 * * SAT}", zone = "Asia/Kolkata")
  public void weekly() {
    if (settings.enabled()) {
      executor.execute(() ->
          accounts.all().stream()
              .filter(StrategyAccount::searches)
              .forEach(a -> {
                if (running.compareAndSet(false, true)) {
                  search(a);
                }
              }));
    }
  }

  /**
   * Starts a search.
   *
   * @param account the account
   * @return {@code false} when one is already running
   */
  public boolean start(StrategyAccount account) {
    if (!running.compareAndSet(false, true)) {
      return false;
    }
    executor.execute(() -> search(account));
    return true;
  }

  /**
   * The newest search of an account.
   *
   * @param account key of the account
   * @return the search, or empty before the first
   */
  public Optional<SearchRun> newest(String account) {
    return store.newest(account);
  }

  /**
   * The newest search of an account that found out something.
   *
   * @param account key of the account
   * @return the search, or empty before the first
   */
  public Optional<SearchRun> newestDone(String account) {
    return store.newestDone(account);
  }

  /** Searches, stores the report and lets the best finds join the league. */
  private void search(StrategyAccount account) {
    Long id = null;
    try {
      long began = System.nanoTime();
      long search = store.start(account.key(), clock.instant());
      id = search;
      long[] last = {0};
      SearchReport report =
          find(
              account,
              line -> {
                long now = System.currentTimeMillis();
                if (now - last[0] >= PROGRESS_EVERY_MS) {
                  last[0] = now;
                  store.progress(search, line);
                }
              });
      store.end(search, SearchRun.Status.DONE, "Done", report, clock.instant());
      log.info(
          "{}: tried {} strategies in {} ms, kept {}, {} passed every check",
          account.key(),
          report.tried(),
          (System.nanoTime() - began) / 1_000_000,
          report.findings().size(),
          report.findings().stream().filter(f -> f.verdict() == Verdict.HELD_UP).count());
      league.welcome(account, report);
    } catch (RuntimeException e) {
      log.warn("{} strategy search stopped", account.key(), e);
      if (id != null) {
        String why = e.getMessage() == null ? "Unknown error" : e.getMessage();
        store.end(id, SearchRun.Status.FAILED, why, null, clock.instant());
      }
    } finally {
      running.set(false);
    }
  }

  /** The search itself: plays every try and judges the best. */
  static SearchReport find(StrategyAccount account, java.util.function.Consumer<String> progress) {
    StrategyAccount.Tries tries = account.tries(progress);
    StrategyJudge judge = new StrategyJudge(tries.from(), tries.to());
    tries.each(played -> {
      judge.add(played);
      if (judge.tried() % 50 == 0) {
        progress.accept("%,d strategies tried".formatted(judge.tried()));
      }
    });
    return new SearchReport(judge.tried(), tries.from(), tries.to(), judge.findings());
  }

  /** Stops the background thread. */
  @Override
  public void destroy() {
    executor.shutdownNow();
  }
}
