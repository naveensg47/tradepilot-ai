import { render, screen, fireEvent } from '@testing-library/react'
import { expect, it } from 'vitest'
import { parseStudy, periods, studyFindings, versions } from '../lib/paired'
import { StrategyComparison } from './StrategyComparison'
function sample() {
  const lines = [
    'market,start,stress,version,dimension,group,signals,censored,entry_fraction,closed,wins,win_fraction,mean_net_R,total_R,profit_factor,drawdown_R,avg_win_R,avg_loss_R,mean_cost_R,mean_over_sd',
  ]
  for (const market of ['XAUTUSD', 'BTCUSD'])
    for (const start of periods)
      for (const stress of ['1.0', '1.5'])
        for (const version of versions) {
          const mean = version === versions[0] ? 0 : market === 'BTCUSD' ? -1 : 1
          lines.push(
            [
              market,
              start,
              stress,
              version,
              'all',
              'all',
              4,
              0,
              0.5,
              2,
              1,
              0.5,
              mean,
              mean * 2,
              (2 + mean) / (2 - mean),
              2 - mean,
              2 + mean,
              -2 + mean,
              0.1,
              mean / Math.sqrt(8),
            ].join(','),
          )
        }
  return lines.join('\n')
}
it('rejects truncated, duplicated and nonnumeric results', () => {
  const csv = sample()
  expect(parseStudy(csv)).toHaveLength(16)
  expect(() => parseStudy(csv.slice(0, csv.lastIndexOf('\n')))).toThrow()
  expect(() => parseStudy(csv + '\n' + csv.split('\n')[1])).toThrow()
  expect(() => parseStudy(csv.replace(',4,0,', ',NaN,0,'))).toThrow()
})
it('updates the paired difference and clears stale results after an invalid file', async () => {
  render(<StrategyComparison />)
  const open = (text: string) =>
    fireEvent.change(screen.getByLabelText('Open metrics.csv locally'), {
      target: { files: [{ size: text.length, text: async () => text }] },
    })
  open(sample())
  expect(await screen.findByText('-1.000 R')).toBeInTheDocument()
  fireEvent.change(screen.getByLabelText('Instrument'), { target: { value: 'XAUTUSD' } })
  expect(screen.getByText('1.000 R')).toBeInTheDocument()
  expect(screen.queryByText('Costs and timing')).toBeNull()
  open('wrong')
  expect(await screen.findByRole('alert')).toBeInTheDocument()
  expect(screen.queryByRole('table')).toBeNull()
})
it('loads a bundled study when present and otherwise offers local import', () => {
  render(<StrategyComparison />)
  const files = import.meta.glob('../../../docs/validation/paired-replay/metrics.csv')
  if (Object.keys(files).length) {
    expect(screen.getByText(/Bundled replay/)).toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('Break down by'), { target: { value: 'direction' } })
    expect(screen.getByText('short')).toBeInTheDocument()
  } else expect(screen.getByText(/Open an ADR-0092/)).toBeInTheDocument()
})

it('requires adequate samples and improvement across every window and cost case', () => {
  const rows = parseStudy(sample())
  expect(studyFindings(rows, 'BTCUSD')).toContain('Too few closed trades')
  const positive = rows.map((r) => ({ ...r, closed: 40 }))
  expect(studyFindings(positive, 'XAUTUSD')).toEqual([])
  const stressed = positive.map((r) =>
    r.version === versions[1] && r.stress === '1.5' && r.start === periods[1]
      ? { ...r, mean: -1, drawdown: 4 }
      : r,
  )
  expect(studyFindings(stressed, 'XAUTUSD')).toContain('Higher drawdown')
  expect(studyFindings(stressed, 'XAUTUSD')).toContain('Nonpositive challenger expectancy')
})

it('keeps matched timing distinct from overall net and follows filters', () => {
  const files = import.meta.glob('../../../docs/validation/entry-delay/results.csv')
  if (!Object.keys(files).length) return
  render(<StrategyComparison />)
  expect(screen.getByText(/68 matched · 0 excluded/)).toBeInTheDocument()
  fireEvent.change(screen.getByLabelText('Instrument'), { target: { value: 'XAUTUSD' } })
  fireEvent.click(screen.getByRole('button', { name: 'Challenger' }))
  expect(screen.getByText(/63 matched · 1 excluded/)).toBeInTheDocument()
  fireEvent.change(screen.getByLabelText('Cost scenario'), { target: { value: '1.5' } })
  expect(screen.getByText(/61 matched · 1 excluded/)).toBeInTheDocument()
  fireEvent.change(screen.getByLabelText('Evaluation window'), { target: { value: periods[0] } })
  expect(screen.getByText(/64 matched · 0 excluded/)).toBeInTheDocument()
})
