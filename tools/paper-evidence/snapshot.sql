\getenv account PAPER_ACCOUNT
-- Use a single as-of timestamp and snapshot for the two overlapping scenarios.
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL timezone='UTC';
SELECT now() AS until, :'cost'::numeric * 1.5 AS stress \gset
SELECT :'symbol' AS instrument, :'since'::timestamptz AS start_utc,
       :'until'::timestamptz AS end_utc, :'cost'::numeric AS normal_points,
       :'stress'::numeric AS stressed_points;
\ir compare.sql
\set cost :stress
\ir compare.sql
COMMIT;
