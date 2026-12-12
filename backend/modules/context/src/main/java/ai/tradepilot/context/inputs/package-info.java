/**
 * Live market inputs for every AI read (ADR-0047): order book liquidity, the dollar, US yields and
 * crude, and high-impact news alerts with forecasts. Each source is a {@link
 * ai.tradepilot.context.inputs.MarketInput}; the {@link ai.tradepilot.context.inputs.MarketInputs}
 * facade joins them and never fails a read because one source is down.
 */
package ai.tradepilot.context.inputs;
