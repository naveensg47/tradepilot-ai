/**
 * Reconciliation (Phase 2c, ADR-0024): at startup and every 20 seconds, follows each real trade on
 * the exchange (entry filled, expired or cancelled; position closed with its exit price, fees and
 * profit) and checks that the exchange shows nothing the app does not know about. A mismatch pauses
 * new trades through the discipline layer's {@code ExchangeSyncStatus} port.
 */
package ai.tradepilot.reconciliation;
