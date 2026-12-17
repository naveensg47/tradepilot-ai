# B11 · Fixed-target entry window

The waiting-trades API returns shadowWindow for each plan. It uses one snapshot of instrument style choices per nonempty request. It never calls an exchange, arms an idea or authorizes a trade.

- firstMinimum is the greater of the effective AI minimum (style target if unset) and the configured cost floor.
- headroom is the estimated movement in the trade direction past the trigger that preserves the original fixed levels. Zero means no extension is allowed. Null means the trigger failed this study or context is missing.
- boundary is trigger plus headroom for a long and trigger minus headroom for a short. A pullback must reach its original side of the trigger. The study never uses a better price to rescue an idea that failed at its trigger.
- limit identifies the tightest constraint or missing context. Monetary fields are decimal strings. Calculations are continuous and conservatively rounded. The boundary is not an order price.

For extension x, remaining TP1 must cover the minimum and exceed configured round-trip costs. Stop distance plus x must fit the style's ATR ceiling. Final reward minus x must cover the style's minimum ratio times the greater of stop distance plus x and the ATR floor. Also apply the existing chase share. ShadowEntryWindow.contains rechecks trigger sense, expiry, stop and the computed boundary against a supplied observation.

Fixed targets intentionally exclude subsequent guard changes, repricing, target relocation, account limits, liquidity and dynamic slippage. Missing ATR, style or cost disables the estimate. The API reports geometry only. It cannot establish a fresh quote or a fill. No trading-path dependency on this result is permitted.

Validated with API and signal module checks (65 and 250 tests). Coverage includes opposite directions, pullback, exact boundaries, configured fallback, absent costs, expiry, final reward, stop width and the API wire contract. No performance inference.
