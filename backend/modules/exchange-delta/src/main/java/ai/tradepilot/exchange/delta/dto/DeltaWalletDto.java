package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/**
 * One row of {@code GET /v2/wallet/balances}: the account's money in one asset.
 *
 * @param assetSymbol asset, for example {@code USD}
 * @param balance total balance, including margin locked in orders and positions
 * @param availableBalance balance free for new orders
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeltaWalletDto(
    @JsonProperty("asset_symbol") String assetSymbol,
    BigDecimal balance,
    @JsonProperty("available_balance") BigDecimal availableBalance) {}
