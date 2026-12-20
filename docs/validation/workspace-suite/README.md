# UI-2 through UI-8 review

Based on master ae8771253ee29a65feba08fbddf8f596d77ddc49. The preview used synthetic cached data in a temporary React harness with network fetches disabled. Prices, balances and performance are illustrative. Unseeded panels remain in loading state.

## Review paths

- UI-2 · Home groups risk, execution and plan checks. Warnings and expired plans take precedence over distance to an unreached trigger.
- UI-3 · Open a market, expand the chart and press Escape from the chart workspace. Inspect a candle to compare decisions.
- UI-4 · Search recorded reads within the current result set and clear the query. Plan counts describe observations only.
- UI-5 · Search finished trades. Running trades and unconfirmed orders remain visible. Existing close eligibility and confirmation still apply.
- UI-6 · Toggle drawdown and inspect individual closes using the slider. Drawdown is the dollar difference from the highest cumulative result since the start of the selected period, including opening zero. Journal navigation follows the loaded record order.
- UI-7 · Check all six settings sections, the discipline edit summary, strategy modes and risk meters. Save and reset timing rules are unchanged.
- UI-8 · Check focus indicators, responsive controls and chart tabs. No accessibility certification or physical device testing.

## Browser evidence

Headless Chrome reported document widths equal to the viewport on Home (1360 and 390), instrument detail (1350 and 360), Reports (390) and the discipline settings shell (1100). In Reports, Arrow Left on the drawdown slider selected trade 1 at $0.00 from trade 2 at −$10.00. Captures precede the final timestamp guards and wide inspector scroll adjustment. No backend, exchange, live or testnet orders.

![Home](home.png)
![Instrument workspace](chart.png)
![Phone Home](phone.png)
![Phone drawdown inspection](reports.png)

Final frontend check passed with Prettier, Oxlint, 351 Vitest tests in 74 files, TypeScript and the Vite production build. Run `npm run check` in `frontend`.
