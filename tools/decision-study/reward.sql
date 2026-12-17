-- Bind since, until, market and cost_floor with psql. Aggregate outputs only.
WITH decisions AS (
 SELECT a.id, a.skip_detail, r.id IS NOT NULL AS fired,
 CASE
 WHEN a.skip_detail LIKE '%The next level%less than%' THEN 'ROOM'
 WHEN a.skip_detail LIKE '%-point target pays only%' THEN 'SWING_STOP'
 WHEN a.skip_detail LIKE '%swing level%comes before the first target%' THEN 'SWING_BEFORE_TP1'
 WHEN a.skip_detail LIKE '%to the nearest swing level%' THEN 'SWING_RATIO'
 WHEN a.skip_detail LIKE '%points of risk%' THEN 'FINAL_RATIO'
 WHEN a.skip_detail LIKE '%first target is only%needed to beat the costs%' THEN 'FIRST_MINIMUM'
 ELSE 'UNKNOWN' END AS reason
 FROM analysis_run a LEFT JOIN ready_trade r ON r.fired_decision_id=a.id
 WHERE a.decided_at>=:'since'::timestamptz AND a.decided_at<:'until'::timestamptz
 AND a.symbol=:'market' AND a.skip_reason='LOW_REWARD_TO_RISK'
), parsed AS (
 SELECT *,regexp_match(skip_detail,
 'The next level [0-9.]+ is only ([0-9]+[.]?[0-9]*) points away, less than ([0-9]+[.]?[0-9]*) of the ([0-9]+[.]?[0-9]*)-point first target$') AS room
 FROM decisions
)
SELECT fired,reason,room[3]::numeric AS planned_points,room[2]::numeric AS required_points,
 count(*) AS cases,count(*) FILTER (WHERE room[1]::numeric<:'cost_floor'::numeric) AS below_scenario_floor,
 percentile_disc(0.5) WITHIN GROUP (ORDER BY room[1]::numeric) AS median_room
FROM parsed GROUP BY 1,2,3,4 ORDER BY 1,2,3,4;
