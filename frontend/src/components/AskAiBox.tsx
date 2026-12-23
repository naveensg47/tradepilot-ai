import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { askQuestion, fetchQuestions, type AskedQuestion, type AskState } from '../api/askApi'
import { ApiError } from '../api/http'
import { questionsLeftLine } from '../lib/askAi'
import { formatPriceToTick, formatWhen } from '../lib/format'

/** Props of {@link AskAiBox}. */
interface AskAiBoxProps {
  symbol: string
  tickSize?: string
  /** Ready-made questions for a tap. */
  suggestions: readonly string[]
}

/**
 * "Ask the AI" under the chart (ADR-0125): the trader questions the plan drawn above and gets a
 * short answer built from the same facts the AI trades on. The newest answer is open, older ones of
 * the last day are folded. It only explains: nothing asked here changes a trade.
 */
export function AskAiBox({ symbol, tickSize, suggestions }: AskAiBoxProps) {
  const client = useQueryClient()
  const key = ['insights', 'questions', symbol]
  const state = useQuery({
    queryKey: key,
    queryFn: () => fetchQuestions(symbol),
    staleTime: 60_000,
    retry: false,
  })
  const [text, setText] = useState('')
  const ask = useMutation({
    mutationFn: (question: string) => askQuestion(symbol, question),
    onSuccess: (answered) => {
      setText('')
      client.setQueryData<AskState>(
        key,
        (old) => old && { ...old, conversation: [...old.conversation, answered] },
      )
    },
    // A failed question can have used money too, so the count is read again either way.
    onSettled: () => client.invalidateQueries({ queryKey: key }),
  })

  const status = state.error instanceof ApiError ? state.error.status : undefined
  // An older server has no questions, another account may not ask, and it can be switched off.
  if (status === 404 || status === 403 || state.data?.enabled === false) return null

  const conversation = state.data?.conversation ?? []
  const newest = conversation.at(-1)
  const older = conversation.slice(0, -1).reverse()
  const left = state.data?.questionsLeft
  const blocked = ask.isPending || !state.data || left === 0
  const send = (question: string) => {
    const q = question.trim()
    if (q && !blocked) ask.mutate(q)
  }
  const submit = (e: FormEvent) => {
    e.preventDefault()
    send(text)
  }
  return (
    <section
      aria-label="Ask the AI"
      className="space-y-2 border-t border-slate-800 px-3 py-3 text-sm"
    >
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="font-semibold text-slate-100">Ask the AI</h2>
        {left !== undefined && (
          <span className="text-xs text-slate-400">{questionsLeftLine(left)}</span>
        )}
      </div>
      {state.error && (
        <p role="alert" className="text-rose-300">
          Could not load your questions.
        </p>
      )}
      <div aria-live="polite" className="space-y-2">
        {ask.isPending ? (
          <div className="rounded-lg bg-slate-950/50 p-3">
            <p className="font-medium text-slate-100">{ask.variables}</p>
            <p className="mt-1 text-slate-400">Reading the chart. This takes a few seconds…</p>
          </div>
        ) : (
          newest && <Exchange item={newest} tickSize={tickSize} />
        )}
      </div>
      {ask.error && (
        <p role="alert" className="text-rose-300">
          {ask.error instanceof ApiError && ask.error.detail
            ? ask.error.detail
            : 'Could not ask right now. Try again in a minute.'}
        </p>
      )}
      <div className="flex flex-wrap gap-1.5">
        {suggestions.map((s) => (
          <button
            key={s}
            type="button"
            disabled={blocked}
            onClick={() => send(s)}
            className="rounded-md border border-slate-700 px-2.5 py-1 text-xs text-slate-300 hover:bg-slate-800 disabled:opacity-40"
          >
            {s}
          </button>
        ))}
      </div>
      <form onSubmit={submit} className="flex items-center gap-2">
        <input
          aria-label="Your question"
          placeholder="Ask about this plan"
          maxLength={state.data?.maxLength}
          value={text}
          onChange={(e) => setText(e.target.value)}
          className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-900 px-3 py-2"
        />
        <button
          type="submit"
          disabled={blocked || !text.trim()}
          className="rounded bg-sky-600 px-4 py-2 font-medium text-white hover:bg-sky-500 disabled:opacity-40"
        >
          Ask
        </button>
      </form>
      <p className="text-xs text-slate-400">
        Answers explain the plan. They never open, close or change a trade.
      </p>
      {older.length > 0 && (
        <details>
          <summary className="cursor-pointer text-sky-300">
            Earlier questions ({older.length})
          </summary>
          <div className="mt-2 space-y-2">
            {older.map((q) => (
              <Exchange key={q.askedAt} item={q} tickSize={tickSize} />
            ))}
          </div>
        </details>
      )}
    </section>
  )
}

/** One question with its answer, what would change it, and the price it was answered at. */
function Exchange({ item, tickSize }: { item: AskedQuestion; tickSize?: string }) {
  return (
    <article className="rounded-lg bg-slate-950/50 p-3">
      <p className="font-medium text-slate-100">{item.question}</p>
      <p className="mt-1 whitespace-pre-line text-slate-300">{item.answer}</p>
      {item.changesMind && (
        <p className="mt-2 text-slate-300">
          <span className="font-medium text-slate-100">What would change this: </span>
          {item.changesMind}
        </p>
      )}
      <p className="mt-2 text-xs text-slate-400">
        {formatWhen(item.askedAt)}
        {item.price && ` · price then ${formatPriceToTick(item.price, tickSize)}`}
      </p>
    </article>
  )
}
