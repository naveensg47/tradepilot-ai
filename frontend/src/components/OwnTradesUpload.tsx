import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { errorText } from '../api/http'
import {
  deleteOwnTrades,
  OWN_TRADES_KEY,
  uploadOwnTrades,
  WITH_RULES_KEY,
} from '../api/ownTradesApi'
import type { HistoryFileKind } from '../api/ownTradesTypes'
import { FILE_KINDS } from '../lib/ownTrades'

/**
 * Choosing Delta's history files, which of them are here, and deleting them (ADR-0160).
 *
 * @param files kinds of file already uploaded
 */
export function OwnTradesUpload({ files }: { files: readonly HistoryFileKind[] }) {
  const queries = useQueryClient()
  const [asking, setAsking] = useState(false)
  const upload = useMutation({
    mutationFn: uploadOwnTrades,
    onSuccess: (report) => {
      queries.setQueryData(OWN_TRADES_KEY, report)
      // The replay belongs to the old files.
      void queries.resetQueries({ queryKey: WITH_RULES_KEY })
    },
  })
  const remove = useMutation({
    mutationFn: deleteOwnTrades,
    onSuccess: () => {
      setAsking(false)
      upload.reset()
      queries.setQueryData(OWN_TRADES_KEY, null)
      queries.removeQueries({ queryKey: WITH_RULES_KEY })
    },
  })
  const error = upload.error ?? remove.error
  const busy = upload.isPending || remove.isPending
  return (
    <section aria-label="Your files" className="surface p-4 sm:p-5">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <ul className="space-y-1.5 text-sm">
          {FILE_KINDS.map(({ kind, title, adds }) => (
            <li key={kind} className="text-slate-400">
              <span aria-hidden className={files.includes(kind) ? 'text-emerald-300' : ''}>
                {files.includes(kind) ? '✓' : '○'}
              </span>{' '}
              <span className="text-slate-200">{title}</span>: {adds}
              <span className="sr-only">{files.includes(kind) ? ', uploaded' : ', missing'}</span>
            </li>
          ))}
        </ul>
        <div className="flex flex-wrap items-center gap-2">
          <label
            className={`desk-link focus-within:outline-2 focus-within:outline-sky-300 ${busy ? 'opacity-50' : 'cursor-pointer'}`}
          >
            {upload.isPending ? 'Reading your files…' : 'Choose files'}
            <input
              type="file"
              accept=".csv,text/csv"
              multiple
              disabled={busy}
              className="sr-only"
              onChange={(e) => {
                const chosen = [...(e.target.files ?? [])]
                // Cleared, so choosing the same file again is noticed.
                e.target.value = ''
                if (chosen.length > 0) upload.mutate(chosen)
              }}
            />
          </label>
          {files.length > 0 && !asking && (
            <button
              type="button"
              disabled={busy}
              onClick={() => setAsking(true)}
              className="px-2 py-2 text-sm text-slate-400 hover:text-white"
            >
              Delete my files
            </button>
          )}
        </div>
      </div>
      {asking && (
        <p className="mt-3 flex flex-wrap items-center gap-3 text-sm text-slate-300">
          Delete the uploaded files and this analysis?
          <button
            type="button"
            disabled={busy}
            onClick={() => remove.mutate()}
            className="rounded-md border border-rose-400/40 px-3 py-1.5 text-rose-300 hover:bg-rose-500/10"
          >
            Delete
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={() => setAsking(false)}
            className="rounded-md border border-slate-700 px-3 py-1.5 hover:bg-slate-800"
          >
            Keep
          </button>
        </p>
      )}
      {error && (
        <p role="alert" className="mt-3 text-sm text-rose-300">
          {errorText(error, 'That did not work. Nothing was changed; try again.')}
        </p>
      )}
      <details className="mt-3 text-sm text-slate-400" open={files.length === 0}>
        <summary className="text-slate-300">How to get these files</summary>
        <ol className="mt-2 list-decimal space-y-1 pl-5">
          <li>Sign in to Delta Exchange and open Transaction Logs.</li>
          <li>Pick the period, for example the last 90 days. Use the same one for all files.</li>
          <li>Download Fill History, Order History and Asset History as CSV.</li>
          <li>Choose all three here together, unchanged. A new file replaces the older one.</li>
        </ol>
        <p className="mt-2">
          The files are saved in TradePilot&apos;s own database, for your login only. They are not
          sent to the AI, and the autopilot never uses them.
        </p>
      </details>
    </section>
  )
}
