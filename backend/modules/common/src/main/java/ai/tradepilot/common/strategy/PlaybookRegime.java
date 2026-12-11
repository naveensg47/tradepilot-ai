package ai.tradepilot.common.strategy;

/**
 * The kinds of market a regime playbook has a slot for (Phase 3, ADR-0032). A playbook holds at
 * most one strategy per slot; the third kind of market, chaotic ("choppy"), never has a slot: the
 * autopilot always stands aside then.
 *
 * <p>The live regime classifier's labels map onto these slots: trending up and trending down both
 * use {@link #TRENDING}, ranging uses {@link #RANGING}, chaotic uses none.
 */
public enum PlaybookRegime {
  /** The market moves clearly one way (up or down). */
  TRENDING,
  /** The market swings sideways between edges. */
  RANGING;

  /**
   * Maps a regime classifier label name onto a playbook slot.
   *
   * @param regimeLabel a {@code MarketRegime} name, for example {@code TRENDING_UP}
   * @return the slot, or {@code null} for a chaotic market (no slot: stand aside)
   */
  public static PlaybookRegime ofLabel(String regimeLabel) {
    return switch (regimeLabel) {
      case "TRENDING_UP", "TRENDING_DOWN" -> TRENDING;
      case "RANGING" -> RANGING;
      default -> null;
    };
  }
}
