import type { Mood, MoodChange, MoodRisk, TradingMoods } from '../api/moodTypes'

/** One line of the preview: what a limit is now and what it becomes. */
export interface MoodLine {
  key: string
  label: string
  from: string
  to: string
  /** An extra sentence when the numbers alone could mislead. */
  note?: string
  effect: MoodChange['effect']
}

/** Name and wording of each limit a mood sets. */
const WORDS: Readonly<Record<string, { label: string; value: (v: string) => string }>> = {
  maxTradesPerDay: { label: 'Trades per day', value: (v) => `up to ${v}` },
  minChecklistScore: { label: 'Minimum signal score', value: (v) => `${v} of 100` },
  goodDayPct: { label: 'A good day starts at', value: (v) => (v === '0' ? 'off' : `${v}% up`) },
  goodDayStop: {
    label: 'After a good day',
    value: (v) => (v === '1' ? 'stop for the day' : 'half size'),
  },
  drawdownBrakePct: {
    label: 'Recovery mode (half size) after a fall of',
    value: (v) => (v === '0' ? 'off' : `${v}%`),
  },
}

/**
 * What a trade risks in plain words, for example "1% per trade, 0.5% on weaker setups".
 *
 * @param risk the real risk, not the limit
 */
export function riskText(risk: MoodRisk): string {
  return risk.bestSetup === risk.otherSetups
    ? `${risk.bestSetup}% per trade`
    : `${risk.bestSetup}% per trade, ${risk.otherSetups}% on weaker setups`
}

/**
 * The preview of one mood. Risk is shown as what a trade really risks; when the limit is higher
 * than that, a note says so, since only the limit may change (ADR-0127).
 *
 * @param mood the mood being looked at
 * @param now what a trade risks with the limits in force
 */
export function moodLines(mood: Mood, now: MoodRisk): MoodLine[] {
  return mood.changes.map((c) => {
    if (c.key === 'riskPct') {
      return {
        key: c.key,
        label: 'Most a trade can risk',
        from: `${now.bestSetup}%`,
        to: `${mood.risk.bestSetup}%`,
        note:
          now.limit === now.bestSetup
            ? undefined
            : `Your limit goes from ${now.limit}% to ${mood.risk.limit}%, but no trade risks more than ${now.bestSetup}% today. Bitcoin and gold trades that move together also share a cap based on this limit.`,
        effect: c.effect,
      }
    }
    const words = WORDS[c.key] ?? { label: c.key, value: (v: string) => v }
    return {
      key: c.key,
      label: words.label,
      from: words.value(c.from),
      to: words.value(c.to),
      effect: c.effect,
    }
  })
}

/**
 * The current mood in a few words: "Calm", "Bold from midnight" or "Your own mix".
 *
 * @param moods the moods as the server sent them
 */
export function currentMoodText(moods: TradingMoods): string {
  const title = moods.moods.find((m) => m.key === moods.current)?.title
  if (!title) {
    return 'Your own mix'
  }
  return moods.waiting ? `${title}, in full from midnight` : title
}
