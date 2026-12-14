/**
 * Telegram delivery (ADR-0049): sends alerts through the free Telegram Bot API as plain text. The
 * bot token is a secret: it is only ever part of the request path and is never logged.
 */
package ai.tradepilot.notification.telegram;
