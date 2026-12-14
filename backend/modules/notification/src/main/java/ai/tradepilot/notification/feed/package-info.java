/**
 * The change feed behind the alerts (ADR-0049): reads new rows from the append-only audit tables
 * other modules already write, turns them into plain-language alerts and remembers how far it got
 * in {@code alert_cursor}, so a restart neither loses nor repeats alerts.
 */
package ai.tradepilot.notification.feed;
