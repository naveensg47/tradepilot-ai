/**
 * Phone commands (Phase 4, ADR-0051): the trader can ask the Telegram bot for {@code /status} and
 * press the panic button with {@code /panic}, which closes everything after a 60-second "Yes, close
 * everything" confirmation.
 *
 * <p>This package holds the rules and the wording. It knows nothing about HTTP: it answers through
 * the {@link ai.tradepilot.notification.command.BotReplies} port, which the Telegram listener
 * implements. Only the trader's own private chat (the chat id in {@code .env}) is ever obeyed.
 */
package ai.tradepilot.notification.command;
