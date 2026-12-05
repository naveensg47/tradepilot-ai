package ai.tradepilot.common.domain;

/** Exchange-neutral lifecycle state of an order. */
public enum OrderState {
  OPEN,
  PENDING,
  FILLED,
  CANCELLED,
  UNKNOWN
}
