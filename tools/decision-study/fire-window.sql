-- Baseline is the recorded TP1 rejection. Watch for a later close with enough room.
-- Require an intact original thesis boundary and a complete window to original expiry.
WITH plans AS (
 SELECT r.id,r.symbol,r.trigger_price,r.stop_price,r.target1_price,
 CASE r.direction WHEN 'LONG' THEN 1 WHEN 'SHORT' THEN -1 END AS side,
 a.close_price AS fired_at,a.decided_at,r.expires_at,
 substring(a.skip_detail FROM 'at least ([0-9]+[.]?[0-9]*) points are needed to beat the costs')::numeric AS minimum
 FROM ready_trade r JOIN analysis_run a ON a.id=r.fired_decision_id
 WHERE a.symbol=:'market' AND r.symbol=a.symbol AND r.status='FIRED'
 AND r.re_entry_of_trade IS NULL AND a.skip_reason='LOW_REWARD_TO_RISK'
 AND a.skip_detail LIKE '%first target is only%'
 AND a.decided_at>=:'since'::timestamptz AND a.decided_at<:'until'::timestamptz
), bars AS (
 SELECT p.*,m.at,c.open IS NULL AS missing,
 CASE WHEN p.side=1 THEN c.low<=p.stop_price OR c.high>=p.target1_price
 ELSE c.high>=p.stop_price OR c.low<=p.target1_price END AS invalid,
 (c.close-p.trigger_price)*side AS extension,
 (p.target1_price-c.close)*side AS room
 FROM plans p
 CROSS JOIN LATERAL generate_series(date_trunc('minute',p.decided_at)+interval '1 minute',
 least(p.expires_at,:'until'::timestamptz)-interval '1 minute',interval '1 minute') m(at)
 LEFT JOIN research_candle c ON c.symbol=p.symbol AND c.timeframe='1m' AND c.open_time=m.at
), observations AS (
 SELECT id,bool_or(missing) AS gap,min(at) FILTER (WHERE invalid) AS invalid_at,
 min(at) FILTER (WHERE room>=greatest(minimum,:'cost_floor'::numeric)
 AND extension BETWEEN 0 AND (target1_price-trigger_price)*side/3
 AND at+interval '1 minute'<expires_at) AS restored_at
 FROM bars GROUP BY id
), scored AS (
 SELECT p.*,CASE
 WHEN p.minimum IS NULL OR p.side IS NULL THEN 'UNKNOWN'
 WHEN p.expires_at>:'until'::timestamptz THEN 'CENSORED'
 WHEN o.id IS NULL THEN 'NO_FULL_MINUTE'
 WHEN o.gap THEN 'INCOMPLETE'
 WHEN o.invalid_at IS NOT NULL AND (o.restored_at IS NULL OR o.invalid_at<=o.restored_at) THEN 'BOUNDARY_FIRST'
 WHEN o.restored_at IS NULL THEN 'NO_CLOSE'
 ELSE 'ROOM_RESTORED' END AS finding
 FROM plans p LEFT JOIN observations o USING(id)
)
SELECT side,minimum,finding,count(*),
 count(*) FILTER(WHERE (target1_price-trigger_price)*side>=minimum AND (target1_price-fired_at)*side<minimum) AS crossed_floor,
 round(min((target1_price-fired_at)*side),3) AS min_room,
 round(max((target1_price-fired_at)*side),3) AS max_room
FROM scored GROUP BY 1,2,3 ORDER BY 1,2,3;
