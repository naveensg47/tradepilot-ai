/**
 * Notification (Phase 4, ADR-0050): short, plain-language push alerts to the trader's Telegram.
 *
 * <p>The module never sits in the trading path. A poller reads the append-only audit tables the
 * other modules already write (trade steps, discipline events, ready trades, nightly reviews) as a
 * change feed, turns new rows into alerts, and sends the ones the trader switched on. An outage
 * watcher adds alerts for Delta or price-feed trouble that lasts. A Telegram failure only delays an
 * alert; it can never stop or slow a trade.
 */
package ai.tradepilot.notification;
