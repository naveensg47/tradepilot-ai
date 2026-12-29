package ai.tradepilot.context.impact;

import java.util.List;

/**
 * Everything known about one kind of news.
 *
 * @param kind the kind
 * @param level the strongest level it reached in any market
 * @param markets one summary per market
 * @param releases every past release per market, newest first
 */
public record KindImpact(
    NewsKind kind, ImpactLevel level, List<MarketImpact> markets, List<PastRelease> releases) {}
