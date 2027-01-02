import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useLayoutEffect, useRef, useState } from 'react'
import { pressKillSwitch } from '../api/autopilotApi'
import type { KillSummary } from '../api/autopilotTypes'
import { ApiError } from '../api/http'

/**
 * The kill switch in the top bar (ADR-0014, ADR-0020): one click opens a confirmation, a second
 * click closes every open trade, cancels every order and stops the autopilot until midnight after
 * the user asks to resume. The result is shown as a short summary. Pressing it twice is safe.
 */
export function KillSwitchButton() {
  const [open, setOpen] = useState(false)
  const trigger = useRef<HTMLButtonElement>(null)
  const dialog = useRef<HTMLDialogElement>(null)
  const dismiss = useRef<HTMLButtonElement>(null)
  useLayoutEffect(() => {
    const node = dialog.current
    const opener = trigger.current
    if (!open || !node) return
    node.showModal()
    dismiss.current?.focus()
    return () => {
      node.close()
      opener?.focus()
    }
  }, [open])
  const queryClient = useQueryClient()
  const kill = useMutation({
    mutationFn: pressKillSwitch,
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['autopilot'] }),
  })

  /** Closes the dialog and forgets the last result. */
  const close = () => {
    setOpen(false)
    if (!kill.isPending) kill.reset()
  }

  return (
    <>
      <button
        type="button"
        ref={trigger}
        onClick={() => setOpen(true)}
        className="rounded-md bg-rose-600 px-3 py-1 text-sm font-semibold whitespace-nowrap text-white hover:bg-rose-500"
      >
        Stop everything
      </button>
      {open && (
        <dialog
          ref={dialog}
          onCancel={(event) => {
            event.preventDefault()
            close()
          }}
          aria-labelledby="kill-title"
          className="m-auto max-h-[90dvh] w-[calc(100%-2rem)] max-w-md space-y-4 overflow-y-auto text-slate-100 backdrop:bg-black/60 rounded-xl border border-rose-500/40 bg-slate-900 p-5"
        >
          <h2 id="kill-title" className="text-lg font-semibold">
            Stop everything?
          </h2>
          <div aria-live="polite">
            {kill.data ? (
              <KillResult summary={kill.data} />
            ) : (
              <p className="text-sm text-slate-300">
                This pauses your autopilot. For the designated owner, it also attempts to close all
                exchange positions and cancel orders. Check the result before resuming.
              </p>
            )}
          </div>
          {kill.error && (
            <p role="alert" className="text-sm text-rose-300">
              Could not reach the server
              {kill.error instanceof ApiError && kill.error.detail
                ? `: ${kill.error.detail}`
                : '.'}{' '}
              Stop unconfirmed. Check the exchange before retrying.
            </p>
          )}
          <div className="flex justify-end gap-2">
            <button
              type="button"
              ref={dismiss}
              onClick={close}
              className="rounded-md border border-slate-700 px-3 py-1.5 text-sm hover:border-slate-500"
            >
              {kill.isPending ? 'Hide while stopping' : kill.data ? 'Close' : 'Cancel'}
            </button>
            {!kill.data && (
              <button
                type="button"
                disabled={kill.isPending}
                onClick={() => kill.mutate()}
                className="rounded-md bg-rose-600 px-3 py-1.5 text-sm font-semibold text-white hover:bg-rose-500 disabled:opacity-60"
              >
                {kill.isPending ? 'Stopping…' : 'Yes, stop everything'}
              </button>
            )}
          </div>
        </dialog>
      )}
    </>
  )
}

/** What the kill switch did, in a few lines. Also shown on the phone Panic page. */
export function KillResult({ summary }: { summary: KillSummary }) {
  const nothing = summary.closedPositions.length === 0 && summary.cancelledOrders.length === 0
  return (
    <div className="space-y-2 text-sm">
      <p className="font-medium text-rose-200">Autopilot stopped.</p>
      {nothing && summary.failures.length === 0 && (
        <p className="text-slate-300">No exchange closures or cancellations reported.</p>
      )}
      {summary.closedPositions.length > 0 && (
        <p className="text-slate-300">Closed: {summary.closedPositions.join(', ')}.</p>
      )}
      {summary.cancelledOrders.length > 0 && (
        <p className="text-slate-300">Cancelled: {summary.cancelledOrders.join(', ')}.</p>
      )}
      {summary.failures.length > 0 && (
        <div role="alert" className="text-amber-200">
          <p>Some steps did not work. Check the exchange yourself:</p>
          <ul className="list-disc pl-5">
            {summary.failures.map((f) => (
              <li key={f}>{f}</li>
            ))}
          </ul>
        </div>
      )}
      <p className="text-slate-400">{summary.resumeInfo}</p>
    </div>
  )
}
