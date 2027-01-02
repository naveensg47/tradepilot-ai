package ai.tradepilot.workshop;

import ai.tradepilot.common.domain.TradingStyle;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/** Everything the workshop stores, in memory, and one account that plays given trades. */
class MemoryWorkshop implements LeagueStore, AdoptionStore, SearchStore, StrategyAccount {

  final List<LeagueMember> members = new ArrayList<>();
  final List<Adoption> adoptions = new ArrayList<>();
  final List<StrategyCard> regulars = new ArrayList<>();
  final List<StrategyCard> hopefuls = new ArrayList<>();
  final Map<String, List<PlayedTrade>> plays = new java.util.HashMap<>();
  SearchRun run;

  /** A card whose kind makes it unique. */
  static StrategyCard card(String kind) {
    return StrategyCard.of(
        "NIFTY50", TradingStyle.SCALP, kind, "5m", "In.", "Out.", Map.of("kind", kind));
  }

  /** One trade of an hour. */
  static PlayedTrade trade(Instant at, double r) {
    return new PlayedTrade(at, at.plusSeconds(3600), 1, 100, 101, r, 0.01, "TIME");
  }

  /** A find with a verdict. */
  static Finding finding(StrategyCard card, Verdict verdict) {
    Slice none = new Slice(20, 12, 0.1, 2, 1);
    Instant t = Instant.EPOCH;
    return new Finding(card, verdict, t, t, t, none, none, 50.0, List.of(), List.of());
  }

  /** Makes a finished search the newest. */
  void found(Finding... findings) {
    Instant t = Instant.EPOCH;
    run =
        new SearchRun(
            1,
            key(),
            SearchRun.Status.DONE,
            "Done",
            t,
            t,
            new SearchReport(100, t, t, List.of(findings)));
  }

  @Override
  public String key() {
    return "test";
  }

  @Override
  public List<Market> markets() {
    return List.of(new Market("NIFTY50", "Nifty 50"));
  }

  @Override
  public Stake stake() {
    return new Stake("INR", 200_000, 10_000);
  }

  @Override
  public List<StrategyCard> regulars() {
    return regulars;
  }

  @Override
  public List<StrategyCard> hopefuls() {
    return hopefuls;
  }

  @Override
  public List<PlayedTrade> playSince(StrategyCard card, Instant since) {
    return plays.getOrDefault(card.id(), List.of()).stream()
        .filter(t -> t.openedAt().isAfter(since))
        .toList();
  }

  @Override
  public List<LeagueMember> members(String account) {
    return List.copyOf(members);
  }

  @Override
  public boolean join(String account, StrategyCard card, Instant at) {
    if (members.stream().anyMatch(m -> m.card().id().equals(card.id()))) {
      return false;
    }
    return members.add(new LeagueMember(members.size() + 1, card, at, null, List.of()));
  }

  @Override
  public void leave(long id, Instant at) {
    change(id, m -> new LeagueMember(m.id(), m.card(), m.joinedAt(), at, m.trades()));
  }

  @Override
  public void add(long id, List<PlayedTrade> trades) {
    change(
        id,
        m -> {
          List<PlayedTrade> all = new ArrayList<>(m.trades());
          all.addAll(trades);
          return new LeagueMember(m.id(), m.card(), m.joinedAt(), m.leftAt(), all);
        });
  }

  private void change(long id, java.util.function.UnaryOperator<LeagueMember> how) {
    members.replaceAll(m -> m.id() == id ? how.apply(m) : m);
  }

  @Override
  public List<Adoption> all(String account) {
    return List.copyOf(adoptions.reversed());
  }

  @Override
  public void adopt(String account, StrategyCard card, String pastTest, Instant at) {
    end(account, card.market(), card.type(), at);
    adoptions.add(new Adoption(adoptions.size() + 1, account, card, pastTest, at, null));
  }

  @Override
  public boolean end(String account, String market, TradingStyle type, Instant at) {
    boolean any = adoptions.stream().anyMatch(a -> a.endedAt() == null);
    adoptions.replaceAll(a ->
        a.endedAt() != null
            ? a
            : new Adoption(a.id(), a.account(), a.card(), a.pastTest(), a.adoptedAt(), at));
    return any;
  }

  @Override
  public long start(String account, Instant at) {
    return 1;
  }

  @Override
  public void progress(long id, String line) {}

  @Override
  public void end(long id, SearchRun.Status status, String line, SearchReport report, Instant at) {
    run = new SearchRun(id, key(), status, line, at, at, report);
  }

  @Override
  public void failRunning(Instant at) {}

  @Override
  public Optional<SearchRun> newest(String account) {
    return Optional.ofNullable(run);
  }

  @Override
  public Optional<SearchRun> newestDone(String account) {
    return newest(account).filter(r -> r.report() != null);
  }

  /** Plays the same tries whenever asked. */
  static StrategyAccount.Tries tries(Instant from, Instant to, List<Try> all) {
    return new Tries() {
      @Override
      public Instant from() {
        return from;
      }

      @Override
      public Instant to() {
        return to;
      }

      @Override
      public void each(Consumer<Try> consumer) {
        all.forEach(consumer);
      }
    };
  }
}
