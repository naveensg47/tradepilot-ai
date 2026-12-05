package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/**
 * Subset of Delta's product (contract specification) object used by the platform.
 *
 * @param id product id
 * @param symbol product symbol
 * @param contractType contract type, for example {@code perpetual_futures}
 * @param tickSize minimum price increment
 * @param contractValue underlying quantity per contract
 * @param state {@code live}, {@code expired} or {@code upcoming}
 * @param tradingStatus {@code operational} or a disrupted mode
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeltaProductDto(
    long id,
    String symbol,
    @JsonProperty("contract_type") String contractType,
    @JsonProperty("tick_size") BigDecimal tickSize,
    @JsonProperty("contract_value") BigDecimal contractValue,
    String state,
    @JsonProperty("trading_status") String tradingStatus) {}
