# Telegram trade charts (ADR-0065)

## What changed
"Trade opened" and "Trade closed" on Telegram now arrive as a chart picture: candles, the entry,
stop and targets 1-3 as labelled lines, red and green zones for risk and reward, and the exit on a
closed trade. The caption is the usual alert text, now with "Targets 2658 / 2666 / 2675" and
"Why: <the AI's reason>". Sample: `/mnt/project-files/screenshots/telegram-charts/`.

## Flow
```
AlertPoller (every 5 s)
  JdbcAlertFeed.tradeSteps   trade_event + trade + signal (TP1-3) + analysis_run (reason)
  → AlertComposer.tradeStep  text (with targets and "Why:")
  → TradeChartAttacher       FILLED / CLOSED only
       candles.findRange     48 candles before the entry … exit (5m → 15m → 1h → 4h to fit 160)
       TradeChartRenderer    Java2D → PNG bytes
  → AlertService.deliver     hasChart? channel.sendPhoto : channel.send
       refused photo → text; network problem → retried next pass
  → TelegramChannel.sendPhoto → TelegramBotApi.upload (multipart/form-data, sendPhoto)
```

## Concepts
- **Java2D.** `BufferedImage` + `Graphics2D` is the JDK's built-in drawing API; `ImageIO` writes
  PNG. Headless mode (`java.awt.headless=true`, Spring Boot's default) lets it run on a server.
- **Scales.** A chart is two mappings: price → pixel row (`y`) and time → pixel column (`x`).
  Everything else is drawing rectangles and lines at those coordinates.
- **multipart/form-data.** How a file is uploaded over HTTP: parts separated by a random
  boundary, each with its own headers. `TelegramBotApi.multipart` builds it by hand (no library).
- **Graceful degradation.** The picture is a nice-to-have, the alert is a must-have, so every
  failure path ends in the text alert.

## How to explore
- `TradeChartRendererTest` writes nothing, but you can render a PNG in a scratch test with
  `Files.write(Path.of("chart.png"), new TradeChartRenderer().render(TradeChartRendererTest.chart(null), 1200, 675))`.
- Set `TRADEPILOT_ALERT_CHARTS_ENABLED=false` to compare with text-only alerts.
- Log lines: `Alert TRADE_OPENED sent with a chart`, or `Chart for trade 12 could not be drawn …`.
