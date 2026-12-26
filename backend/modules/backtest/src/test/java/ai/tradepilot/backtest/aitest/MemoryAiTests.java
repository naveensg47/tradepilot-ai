package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.judge.SetupJudgement;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** {@link AiTestRepository} in memory, for tests of the service without a database. */
final class MemoryAiTests implements AiTestRepository {

  /** A stored question. */
  static final class Row {
    final AiTestQuestion question;
    String status = "WAITING";
    Long group;
    ReadScore score;

    Row(AiTestQuestion question) {
      this.question = question;
    }
  }

  /** A stored group. */
  static final class GroupRow {
    AiTestGroup group;
    BigDecimal cost;
    boolean ended;
  }

  AiTest test;

  /** Moments other versions answered in earlier tests. */
  List<Instant> known = List.of();

  final Map<Long, Row> rows = new LinkedHashMap<>();
  final List<GroupRow> groups = new ArrayList<>();

  /** Cost of all groups, open ones at the most they can cost. */
  BigDecimal spent() {
    return groups.stream()
        .map(g -> g.cost == null ? g.group.reservedUsd() : g.cost)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  @Override
  public long create(
      UUID userId,
      AiTestRequest request,
      String model,
      BigDecimal estimatedUsd,
      BigDecimal maxUsd,
      Instant at) {
    test =
        new AiTest(
            1,
            userId,
            AiTestStatus.PREPARING,
            request,
            model,
            null,
            estimatedUsd,
            maxUsd,
            BigDecimal.ZERO,
            0,
            0,
            0,
            at,
            null);
    return 1;
  }

  @Override
  public Optional<AiTest> active() {
    return Optional.ofNullable(test).filter(t -> t.status().active()).map(t -> current());
  }

  @Override
  public Optional<AiTest> find(UUID userId, long id) {
    return Optional.of(current());
  }

  private AiTest current() {
    return with(test.status(), test.note());
  }

  private AiTest with(AiTestStatus status, String note) {
    return new AiTest(
        test.id(),
        test.userId(),
        status,
        test.request(),
        test.model(),
        note,
        test.estimatedUsd(),
        test.maxUsd(),
        spent(),
        rows.size(),
        count("ANSWERED"),
        count("FAILED"),
        test.startedAt(),
        null);
  }

  int count(String status) {
    return (int) rows.values().stream().filter(r -> r.status.equals(status)).count();
  }

  @Override
  public List<AiTest> recent(UUID userId, int limit) {
    return List.of(current());
  }

  @Override
  public void note(long id, String note) {
    test = with(test.status(), note);
  }

  @Override
  public void begin(long id, List<AiTestQuestion> questions) {
    long next = 1;
    for (AiTestQuestion q : questions) {
      rows.put(
          next, new Row(new AiTestQuestion(next, id, q.symbol(), q.at(), q.version(), q.signal())));
      next++;
    }
    test = with(AiTestStatus.RUNNING, null);
  }

  @Override
  public boolean finish(long id, AiTestStatus status, String note, Instant at) {
    if (!test.status().active()) {
      return false;
    }
    rows.values().removeIf(r -> r.status.equals("WAITING"));
    test = with(status, note);
    return true;
  }

  @Override
  public List<AiTestQuestion> waiting(long testId) {
    return rows.values().stream()
        .filter(r -> r.status.equals("WAITING"))
        .map(r -> r.question)
        .toList();
  }

  @Override
  public long openGroup(
      long testId, List<AiTestQuestion> questions, BigDecimal reservedUsd, Instant at) {
    GroupRow row = new GroupRow();
    row.group = new AiTestGroup(groups.size() + 1L, testId, null, at, reservedUsd);
    groups.add(row);
    for (AiTestQuestion q : questions) {
      rows.get(q.id()).status = "ASKED";
      rows.get(q.id()).group = row.group.id();
    }
    return row.group.id();
  }

  @Override
  public void sent(long groupId, String providerId) {
    GroupRow row = groups.get((int) groupId - 1);
    AiTestGroup g = row.group;
    row.group = new AiTestGroup(g.id(), g.testId(), providerId, g.sentAt(), g.reservedUsd());
  }

  @Override
  public List<AiTestGroup> openGroups() {
    return groups.stream().filter(g -> !g.ended).map(g -> g.group).toList();
  }

  @Override
  public List<AiTestQuestion> questionsOf(long groupId) {
    return rows.values().stream()
        .filter(r -> r.status.equals("ASKED") && r.group == groupId)
        .map(r -> r.question)
        .toList();
  }

  @Override
  public void answered(long questionId, SetupJudgement judgement, ReadScore score) {
    rows.get(questionId).status = "ANSWERED";
    rows.get(questionId).score = score;
  }

  /** Verdicts on signals. */
  final List<SignalScore> verdicts = new ArrayList<>();

  @Override
  public List<Instant> usedSignals(String symbol, String model) {
    return List.of();
  }

  @Override
  public void signalAnswered(long questionId, SetupJudgement judgement, SignalScore score) {
    rows.get(questionId).status = "ANSWERED";
    verdicts.add(score);
  }

  @Override
  public List<SignalScore> signalScores(UUID userId, String model, String version) {
    return List.copyOf(verdicts);
  }

  @Override
  public void failed(long questionId, String problem) {
    rows.get(questionId).status = "FAILED";
  }

  @Override
  public void closeGroup(long groupId, BigDecimal costUsd, Instant at) {
    GroupRow row = groups.get((int) groupId - 1);
    row.cost = costUsd;
    row.ended = true;
    for (AiTestQuestion q : questionsOf(groupId)) {
      if (test.status() == AiTestStatus.RUNNING) {
        rows.get(q.id()).status = "WAITING";
      } else {
        rows.remove(q.id());
      }
    }
  }

  @Override
  public int unsentGroups(long testId) {
    return (int) groups.stream().filter(g -> g.ended && g.group.providerId() == null).count();
  }

  @Override
  public List<Instant> usedMoments(String symbol, String model) {
    return List.of();
  }

  @Override
  public List<Instant> newTo(UUID userId, String symbol, String model, List<String> versions) {
    return known;
  }

  @Override
  public List<Scoreboard.Scored> scored(UUID userId, String model) {
    return rows.values().stream()
        .filter(r -> r.score != null)
        .map(r -> new Scoreboard.Scored(r.question.at().toString(), r.question.version(), r.score))
        .toList();
  }

  @Override
  public Optional<BigDecimal> averageCost(String model, int least) {
    return Optional.empty();
  }
}
