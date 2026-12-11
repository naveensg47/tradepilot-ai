-- ADR-0038 (Naveen, 2026-12-11): default risk per trade 3%, and every limit the trader sets may go
-- up to 50 (50% risk or daily loss, 50x leverage). The database caps follow the new outer limits.

ALTER TABLE discipline_profile DROP CONSTRAINT discipline_risk_cap_ck;
ALTER TABLE discipline_profile DROP CONSTRAINT discipline_leverage_cap_ck;
ALTER TABLE discipline_profile DROP CONSTRAINT discipline_loss_pct_ck;
ALTER TABLE discipline_profile
    ADD CONSTRAINT discipline_risk_cap_ck CHECK (risk_pct > 0 AND risk_pct <= 50);
ALTER TABLE discipline_profile
    ADD CONSTRAINT discipline_leverage_cap_ck CHECK (max_leverage >= 1 AND max_leverage <= 50);
ALTER TABLE discipline_profile
    ADD CONSTRAINT discipline_loss_pct_ck CHECK (daily_loss_pct > 0 AND daily_loss_pct <= 50);

ALTER TABLE trade DROP CONSTRAINT trade_risk_cap_ck;
ALTER TABLE trade ADD CONSTRAINT trade_risk_cap_ck CHECK (risk_pct > 0 AND risk_pct <= 50);

ALTER TABLE pre_trade_check DROP CONSTRAINT pre_trade_check_risk_ck;
ALTER TABLE pre_trade_check
    ADD CONSTRAINT pre_trade_check_risk_ck CHECK (allowed_risk_pct > 0 AND allowed_risk_pct <= 50);

-- Accounts still on the old 0.5% default move to the new 3% default; any other value was chosen by
-- the trader and stays.
UPDATE discipline_profile SET risk_pct = 3, updated_at = now() WHERE risk_pct = 0.5;

COMMENT ON CONSTRAINT discipline_risk_cap_ck ON discipline_profile IS
  'Why: risk per trade may be set up to 50% (ADR-0038); the default is 3%.';
