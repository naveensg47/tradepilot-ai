package ai.tradepilot.signal.whatif;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the "what if" report, under {@code tradepilot.what-if}.
 *
 * @param minCalls fewest finished calls a group needs before a finding is drawn from it
 * @param reviewDays days of calls whose findings the nightly review reads
 */
@ConfigurationProperties("tradepilot.what-if")
public record WhatIfSettings(@DefaultValue("8") int minCalls, @DefaultValue("14") int reviewDays) {}
