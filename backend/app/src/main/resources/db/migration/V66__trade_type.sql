-- Trade types (ADR-0114): on its own read the AI now picks, for every trade, whether it is a scalp
-- (5 minute chart), an intraday trade (15 minute chart) or a swing (1 hour chart). The type sets the
-- allowed stop range and how the open trade is managed (which candles it trails on, how long it may
-- stay open), and the Trades page groups results by it.
--
-- signal.trading_style: the trade's type; NULL on older signals (they followed the instrument's
-- trading style, shown as such).
-- signal.style_timeframe / signal.style_atr: the candle size the type is read on and that chart's
-- average candle range at the entry; the trade manager trails and times the trade on them. NULL
-- means the signal candle and its ATR, as before.
ALTER TABLE signal
    ADD COLUMN trading_style   TEXT,
    ADD COLUMN style_timeframe TEXT,
    ADD COLUMN style_atr       NUMERIC,
    ADD CONSTRAINT signal_trading_style_ck
        CHECK (trading_style IS NULL OR trading_style IN ('SCALP', 'INTRADAY', 'SWING'));

-- ready_trade.trading_style: the type the AI gave a trade on its map; NULL on older rows.
ALTER TABLE ready_trade
    ADD COLUMN trading_style TEXT,
    ADD CONSTRAINT ready_trade_trading_style_ck
        CHECK (trading_style IS NULL OR trading_style IN ('SCALP', 'INTRADAY', 'SWING'));
