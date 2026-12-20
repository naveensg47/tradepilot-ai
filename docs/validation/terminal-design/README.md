# Trading terminal visual review

All screenshots use temporary synthetic browser fixtures. Prices, balances, connection indicators and win rates are examples. No credentials, real account data, model calls or exchange traffic were used to generate them.

[Desktop Home](dashboard.png) · [Phone Home](mobile.png) · [Markets](markets.png)

The shared shell groups navigation and keeps the mode and emergency action in the top bar. Desktop and phone Home show the same account metrics. Chart windows use the most recent 12, 72 or 288 five-minute candles including the active bucket. Changes are calculated from the first open to the latest close. The window can include an unfinished candle. Partial windows, gaps and stale feeds suppress the percentage. Use the pointer or keyboard range control to inspect closes. Each symbol links to its full chart.

Validated on master 940f5318af615de9eeac9b7331fa73101792e55e plus the UI changes. Local Chrome previews included 320, 390 and 680 pixel frames and desktop Home, Markets and the Review loading layout. Frontend npm run check passed formatting, lint, 350 tests, TypeScript and production build. Review the signed-in experience against a real account separately. No backend or execution changes.
