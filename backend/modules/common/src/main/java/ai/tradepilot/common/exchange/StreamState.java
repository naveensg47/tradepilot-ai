package ai.tradepilot.common.exchange;

/** Connection state of a {@link MarketDataStream}, reported to listeners and shown in the UI. */
public enum StreamState {
  /** Not started yet, or stopped on purpose. */
  STOPPED,
  /** Opening the first connection. */
  CONNECTING,
  /** Connected and subscribed; ticks are flowing. */
  CONNECTED,
  /** The connection dropped; waiting for the next reconnect attempt. */
  RECONNECTING
}
