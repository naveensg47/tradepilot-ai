package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import ai.tradepilot.common.domain.*;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.execution.trade.*;
import ai.tradepilot.reconciliation.ReconciliationStatus;
import ai.tradepilot.reconciliation.TradeReconciler;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class RestartDrillIT {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-000000000011");
  private static final Instant CREATED = Instant.parse("2026-01-01T00:00:00Z");

  @Test
  void recoverLostAcknowledgement(@TempDir Path dir) throws Exception {
    try (var pg = new PostgreSQLContainer(PostgresTestContainer.IMAGE)) {
      int seconds = Integer.parseInt(System.getenv().getOrDefault("N7_SECONDS", "1"));
      assertThat(seconds).isBetween(1, 86400);
      pg.withDatabaseName("restart_" + UUID.randomUUID().toString().replace("-", ""));
      pg.start();
      var work = Files.createDirectories(dir.resolve("isolated/app"));
      for (String phase : List.of("interrupt", "unowned", "recover", "verify")) {
        var pb =
            new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx384m",
                "-cp",
                System.getProperty("drill.classpath"),
                RestartDrillIT.class.getName(),
                phase);
        pb.directory(work.toFile());
        var env = pb.environment();
        env.clear();
        if (!phase.equals("unowned"))
          env.put("TRADEPILOT_TRADING_EXCHANGE_OWNER_ID", OWNER.toString());
        env.put("DB_URL", pg.getJdbcUrl());
        env.put("DB_USERNAME", pg.getUsername());
        env.put("DB_PASSWORD", pg.getPassword());
        env.put("DRILL_SECONDS", Integer.toString(seconds));
        var child = pb.inheritIO().start();
        try {
          assertThat(child.waitFor(120L + seconds, TimeUnit.SECONDS)).as(phase).isTrue();
          assertThat(child.exitValue()).as(phase).isEqualTo(phase.equals("interrupt") ? 17 : 0);
        } finally {
          if (child.isAlive()) child.destroyForcibly().waitFor();
        }
      }
    }
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Simulation {
    @Bean
    @Primary
    ExchangeGateway simulatedGateway() {
      var gateway = mock(ExchangeGateway.class);
      when(gateway.tradingConfigured()).thenReturn(true);
      when(gateway.getPositions()).thenReturn(List.of(new Position("BTCUSD", 50, null)));
      when(gateway.getOpenOrders()).thenReturn(List.of(stopLoss()));
      when(gateway.findOrder("tp-1")).thenReturn(Optional.of(entry(OrderState.FILLED, 0)));
      return gateway;
    }

    @Bean
    TaskScheduler taskScheduler() {
      return mock(TaskScheduler.class);
    }
  }

  public static void main(String[] args) {
    assertThat(args).hasSize(1);
    assertThat(System.getenv("DRILL_SECONDS")).isNotBlank();
    assertThat(System.getenv("DB_URL"))
        .matches("jdbc:postgresql://[^/]+/restart_[0-9a-f]{32}([?].*)?");
    if (args[0].equals("unowned")) {
      org.assertj.core.api.Assertions.assertThatThrownBy(() -> boot().close())
          .hasRootCauseInstanceOf(IllegalStateException.class)
          .rootCause()
          .hasMessageContaining("Live trades belong to")
          .hasMessageContaining(OWNER.toString());
      return;
    }
    run(args[0]);
  }

  private static org.springframework.context.ConfigurableApplicationContext boot() {
    return new SpringApplicationBuilder(TradePilotApplication.class, Simulation.class)
        .run(
            "--server.port=0",
            "--server.address=127.0.0.1",
            "--spring.config.location=classpath:/application.yml,classpath:/config/application.yml",
            "--logging.level.root=WARN");
  }

  private static void run(String phase) {
    try (var app = boot()) {
      var jdbc = app.getBean(JdbcTemplate.class);
      var trades = app.getBean(TradeRepository.class);
      var status = app.getBean(ReconciliationStatus.class);
      var runner = app.getBean(TradeReconciler.class);
      var gateway = app.getBean(ExchangeGateway.class);
      assertThat(mockingDetails(gateway).isMock()).isTrue();
      assertThat(status.readyForEntry(OWNER)).isFalse();
      if (phase.equals("interrupt")) {
        seed(jdbc, trades);
        Runtime.getRuntime().halt(17);
      }
      var before = trades.findLive().getFirst();
      assertThat(before.status())
          .isEqualTo(phase.equals("recover") ? TradeStatus.PLACING : TradeStatus.OPEN);
      assertThat(trades.insert(before)).isEmpty();
      runner.reconcile();
      assertThat(status.readyForEntry(OWNER)).isTrue();
      verify(gateway, times(phase.equals("recover") ? 1 : 0)).findOrder("tp-1");
      if (phase.equals("verify")) {
        when(gateway.getOpenOrders()).thenReturn(List.of());
        runner.reconcile();
        assertThat(status.readyForEntry(OWNER)).isFalse();
        when(gateway.getOpenOrders()).thenReturn(List.of(stopLoss()));
        runner.reconcile();
        assertThat(status.readyForEntry(OWNER)).isTrue();
        when(gateway.getPositions()).thenThrow(new IllegalStateException("simulated outage"));
        runner.reconcile();
        assertThat(status.readyForEntry(OWNER)).isFalse();
        doReturn(List.of(new Position("BTCUSD", 50, null))).when(gateway).getPositions();
        soak(runner, status, gateway);
      }
      assertThat(trades.findLive()).hasSize(1);
      var live = trades.findLive().getFirst();
      assertThat(live.id()).isEqualTo(before.id());
      assertThat(live.status()).isEqualTo(TradeStatus.OPEN);
      assertThat(live.exchangeOrderId()).isEqualTo(777L);
      assertThat(live.contractValue()).isEqualByComparingTo("0.001");
      assertThat(live.entryPrice()).isEqualByComparingTo("96000");
      assertThat(live.stopPrice()).isEqualByComparingTo("95000");
      assertThat(live.riskPct()).isEqualByComparingTo("0.5");
      assertThat(live.filledContracts()).isEqualTo(50);
      assertThat(trades.events(live.id()).stream().filter(e -> e.type() == TradeEventType.FILLED))
          .hasSize(1);
      assertThat(jdbc.queryForObject("select count(*) from trade", Integer.class)).isOne();
      verifyReadsOnly(gateway);
    }
  }

  private static void verifyReadsOnly(ExchangeGateway gateway) {
    assertThat(mockingDetails(gateway).getInvocations())
        .allMatch(i ->
            List.of("getPositions", "getOpenOrders", "tradingConfigured", "findOrder")
                .contains(i.getMethod().getName()));
  }

  private static void soak(
      TradeReconciler runner, ReconciliationStatus status, ExchangeGateway gateway) {
    long start = System.nanoTime(), max = 0;
    int seconds = Integer.parseInt(System.getenv("DRILL_SECONDS"));
    long cycles = 0;
    long[] millis = new long[10001];
    do {
      long tick = System.nanoTime();
      runner.reconcile();
      long elapsed = System.nanoTime() - tick;
      max = Math.max(max, elapsed);
      millis[(int) Math.min(10000, (elapsed + 999999) / 1000000)]++;
      assertThat(status.readyForEntry(OWNER)).isTrue();
      if (++cycles % 100 == 0) {
        verifyReadsOnly(gateway);
        clearInvocations(gateway);
      }
    } while (System.nanoTime() - start < seconds * 1000000000L);
    int p95 = 0;
    long count = millis[0];
    while (count < Math.ceil(cycles * 0.95)) count += millis[++p95];
    System.out.printf(
        "N7 cycles=%d seconds=%d p95BucketMs=%d maxMicros=%d%n", cycles, seconds, p95, max / 1000);
  }

  private static void seed(JdbcTemplate jdbc, TradeRepository trades) {
    var user = OWNER;
    var now = CREATED;
    jdbc.update(
        "INSERT INTO app_user (id,email,password_hash,role,status,created_at) VALUES (?,'drill@example.com','x','USER','ACTIVE',now())",
        user);
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome, skip_reason) VALUES (9001, 'BTCUSD', '1h', now(), now(),"
            + " 96000, 'SKIPPED', 'TEST')");
    Long checkId =
        jdbc.queryForObject(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode) VALUES (9001, ?, true, 'ACTIVE', '[]',"
                + " 0.5, now(), 'EXCHANGE') RETURNING id",
            Long.class,
            user);

    ManagedTrade draft =
        new ManagedTrade(
            null,
            checkId,
            9001,
            user,
            "BTCUSD",
            Direction.LONG,
            TradeStatus.PLACING,
            "tp-1",
            null,
            0,
            0,
            null,
            new BigDecimal("96000"),
            new BigDecimal("95000"),
            new BigDecimal("99000"),
            null,
            null,
            null,
            null,
            new BigDecimal("0.5"),
            null,
            null,
            null,
            null,
            now.plusSeconds(3600),
            now,
            null,
            null,
            now);

    var saved = trades.insert(draft).orElseThrow();
    trades.update(
        saved.sized(
            50, new BigDecimal("0.001"), new BigDecimal("50"), new BigDecimal("10000"), now));
  }

  private static ExchangeOrder entry(OrderState state, long unfilled) {
    return new ExchangeOrder(
        777,
        "tp-1",
        "BTCUSD",
        OrderSide.BUY,
        OrderType.LIMIT,
        50,
        unfilled,
        new BigDecimal("96000"),
        state,
        CREATED,
        unfilled == 50 ? null : new BigDecimal("96000"),
        null,
        false,
        null);
  }

  private static ExchangeOrder stopLoss() {
    return new ExchangeOrder(
        888,
        null,
        "BTCUSD",
        OrderSide.SELL,
        OrderType.MARKET,
        50,
        50,
        null,
        OrderState.PENDING,
        CREATED,
        null,
        null,
        true,
        StopKind.STOP_LOSS);
  }
}
