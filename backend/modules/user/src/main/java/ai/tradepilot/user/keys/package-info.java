/**
 * Exchange API keys saved in Settings (ADR-0057): stored encrypted, one per account, and handed to
 * the exchange adapter through {@link ai.tradepilot.common.exchange.StoredApiKeys} so the adapter
 * never depends on this module.
 */
package ai.tradepilot.user.keys;
