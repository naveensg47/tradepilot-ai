-- Testnet trades judged on the real market (ADR-0113). The AI plans on real-market prices; a
-- testnet order is moved to the testnet's price. This records by how much, so the trade manager can
-- compare the real market's live price with the trade's stop and targets, and close the testnet
-- position when the real market (not the drifting testnet price) reaches them.

ALTER TABLE trade ADD COLUMN price_shift NUMERIC;
COMMENT ON COLUMN trade.price_shift IS
  'Testnet price minus real-market price when the order was sent (ADR-0113). Real-market level + '
  'price_shift = the level on the testnet. NULL on the real account and for trades from before.';
