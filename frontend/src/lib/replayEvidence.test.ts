import { expect, it } from 'vitest'
import { evidence } from './replayEvidence'
import { parseStudy } from './paired'

const reports = import.meta.glob<string>(
  [
    '../../../docs/validation/paired-replay/metrics.csv',
    '../../../docs/validation/paired-replay/costs.csv',
    '../../../docs/validation/entry-delay/results.csv',
  ],
  { query: '?raw', import: 'default', eager: true },
)
const source = reports['../../../docs/validation/paired-replay/metrics.csv']
it.skipIf(!source)('checks associations for every arm and rejects inconsistent evidence', () => {
  const rows = parseStudy(source).filter((r) => r.dimension === 'all')
  expect(rows).toHaveLength(16)
  for (const row of rows) {
    expect(evidence(row)).toBeDefined()
    expect(evidence({ ...row, mean: 42 })).toBeUndefined()
    expect(evidence(row, {})).toBeUndefined()
  }
  const key = '../../../docs/validation/paired-replay/costs.csv'
  expect(
    evidence(rows[0], {
      ...reports,
      [key]: reports[key] + '\n' + reports[key].split('\n').slice(1).join('\n'),
    }),
  ).toBeUndefined()
})
