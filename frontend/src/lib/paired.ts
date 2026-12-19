// Strict numeric CSV emitted by the ADR-0092 runner. It has no free text or quoted fields.
const header =
  'market,start,stress,version,dimension,group,signals,censored,entry_fraction,closed,wins,win_fraction,mean_net_R,total_R,profit_factor,drawdown_R,avg_win_R,avg_loss_R,mean_cost_R,mean_over_sd'
export const versions = ['pullback-v1', 'stable-playbook-v1'] as const
export const periods = ['2026-10-01T00:00:00Z', '2026-11-01T00:00:00Z']
export const groups = ['all', 'direction', 'family', 'regime', 'UTC']
export function parseStudy(text: string) {
  const lines = text.trim().split(/\r?\n/)
  if (lines.shift() !== header || lines.length > 2000) throw new Error('Unsupported report')
  const keys = new Set<string>()
  const rows = lines.map((line) => {
    const parts = line.split(',')
    const [market, start, stress, version, dimension, group] = parts
    const key = parts.slice(0, 6).join(',')
    if (
      keys.has(key) ||
      parts.length !== 20 ||
      !['BTCUSD', 'XAUTUSD'].includes(market) ||
      !periods.includes(start) ||
      !['1.0', '1.5'].includes(stress) ||
      !versions.some((v) => v === version) ||
      !groups.includes(dimension) ||
      !/^[A-Za-z0-9_-]{1,32}$/.test(group)
    )
      throw new Error('Invalid cohort')
    keys.add(key)
    const values = parts.slice(6).map((raw) => {
      if (raw === '') return null
      if (!/^-?\d+(\.\d+)?([eE][+-]?\d+)?$/.test(raw) || !Number.isFinite(Number(raw)))
        throw new Error('Invalid metric')
      return Number(raw)
    })
    const [
      signals,
      censored,
      conversion,
      closed,
      wins,
      winRate,
      mean,
      total,
      factor,
      drawdown,
      win,
      loss,
      cost,
      adjusted,
    ] = values
    if (
      closed == null ||
      !Number.isSafeInteger(closed) ||
      closed < 0 ||
      wins == null ||
      !Number.isSafeInteger(wins) ||
      wins < 0 ||
      wins > closed ||
      (closed > 0 &&
        (mean == null ||
          total == null ||
          winRate == null ||
          Math.abs(winRate - wins / closed) > 0.00001 ||
          Math.abs(mean * closed - total) > 0.00001 * (closed + 1))) ||
      (dimension === 'all' &&
        (group !== 'all' ||
          signals == null ||
          censored == null ||
          !Number.isSafeInteger(signals) ||
          !Number.isSafeInteger(censored) ||
          censored < 0 ||
          signals < closed + censored ||
          (signals > 0 &&
            (conversion == null ||
              Math.abs(conversion - (closed + censored) / signals) > 0.00001))))
    )
      throw new Error('Inconsistent report')
    return {
      market,
      start,
      stress,
      version,
      dimension,
      group,
      signals,
      censored,
      conversion,
      closed,
      wins,
      winRate,
      mean,
      total,
      factor,
      drawdown,
      win,
      loss,
      cost,
      adjusted,
    }
  })
  for (const market of ['BTCUSD', 'XAUTUSD'])
    for (const start of periods)
      for (const stress of ['1.0', '1.5'])
        for (const version of versions)
          if (!keys.has([market, start, stress, version, 'all', 'all'].join(',')))
            throw new Error('Missing comparison')
  return rows
}
export type StudyRow = ReturnType<typeof parseStudy>[number]
