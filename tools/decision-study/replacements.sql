-- Market-only retrospective. Each original plan remains cancelled in the baseline.
-- The challenger watches the original price boundaries without submitting an order.
WITH plans AS (
 SELECT r.id,r.symbol,r.direction,r.trigger_price AS trigger,r.stop_price AS stop,
        r.target1_price AS tp,
        r.price_at_arming,r.closed_at,r.expires_at,
        CASE r.closed_detail WHEN 'A newer read replaced it' THEN 'LEGACY'
          WHEN 'A newer read moved it' THEN 'MOVED'
          WHEN 'Cancelled by the AI''s newer read' THEN 'CANCELLED'
          WHEN 'The trade map holds four; oldest gave way' THEN 'CAPACITY'
          ELSE 'UNKNOWN' END AS policy
 FROM ready_trade r
 WHERE r.created_at>=:'since'::timestamptz AND r.expires_at<=:'until'::timestamptz
 AND r.closed_at<r.expires_at AND r.status='REPLACED' AND r.re_entry_of_trade IS NULL
), minutes AS (
 SELECT p.*,m.at,c.open,c.high,c.low,
 CASE WHEN p.trigger>=p.price_at_arming THEN c.high>=p.trigger ELSE c.low<=p.trigger END AS touched,
 CASE WHEN p.direction='LONG' THEN p.price_at_arming>p.stop AND c.low<=p.stop
      ELSE p.price_at_arming<p.stop AND c.high>=p.stop END AS invalidated,
 CASE WHEN p.direction='LONG' THEN c.open>p.trigger+(p.tp-p.trigger)/3
      ELSE c.open<p.trigger+(p.tp-p.trigger)/3 END AS extended
 FROM plans p
 CROSS JOIN LATERAL generate_series(date_trunc('minute',p.closed_at)+interval '1 minute',
 p.expires_at-interval '1 minute',interval '1 minute') m(at)
 LEFT JOIN research_candle c ON c.symbol=p.symbol AND c.timeframe='1m' AND c.open_time=m.at
), observed AS (
 SELECT id,bool_or(open IS NULL) AS gap,
        min(at) FILTER (WHERE touched) AS first_touch,
        min(at) FILTER (WHERE invalidated) AS first_stop
 FROM minutes GROUP BY id
), paired AS (
 SELECT p.symbol,p.policy,p.direction,
 CASE WHEN o.id IS NULL THEN 'NO_FULL_MINUTE'
      WHEN o.gap OR p.price_at_arming IS NULL THEN 'INCOMPLETE'
      WHEN o.first_stop=o.first_touch THEN 'AMBIGUOUS'
      WHEN o.first_stop IS NOT NULL AND (o.first_touch IS NULL OR o.first_stop<o.first_touch) THEN 'STOP_FIRST'
      WHEN o.first_touch IS NULL THEN 'NO_TOUCH'
      WHEN m.extended THEN 'EXTENDED_OPEN'
      ELSE 'LEVEL_SEEN' END AS observation
 FROM plans p LEFT JOIN observed o ON p.id=o.id
 LEFT JOIN minutes m ON m.id=p.id AND m.at=o.first_touch
)
SELECT symbol,policy,direction,observation,count(*) FROM paired
GROUP BY 1,2,3,4 ORDER BY 1,2,3,4;
