import type { TradeReview } from '../api/tradeReviewTypes'

/** Points with at most one decimal. */
function points(value: string): string {
  return Number(value).toLocaleString('en-US', { maximumFractionDigits: 1 })
}

/** First letter in upper case. */
function sentence(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1)
}

/**
 * The autopilot's review of one closed trade (ADR-0135): what went right, what went wrong, the
 * lesson, and under it what the price really did.
 */
export function TradeReviewNote({ review }: { review: TradeReview }) {
  const parts = [
    ['Went right', review.wentRight, 'text-emerald-300'],
    ['Went wrong', review.wentWrong, 'text-rose-300'],
    ['Lesson', review.lesson, 'text-sky-300'],
  ] as const
  return (
    <div className="space-y-2 text-sm">
      {review.byAi ? (
        <dl className="space-y-1">
          {parts.map(([label, text, tone]) => (
            <div key={label} className="sm:flex sm:gap-3">
              <dt className={`shrink-0 text-xs font-medium sm:w-24 sm:pt-0.5 ${tone}`}>{label}</dt>
              <dd className="text-slate-200">{text}</dd>
            </div>
          ))}
        </dl>
      ) : (
        <p className="text-slate-400">
          The AI has not written this review yet and will try again. {review.unavailable}
        </p>
      )}
      {review.best !== null && review.worst !== null && (
        <p className="text-xs text-slate-400">
          While open: up to {points(review.best)} points in its favour, {points(review.worst)}{' '}
          against.
          {review.after && ` After the exit: ${review.after}`}
        </p>
      )}
      {review.cause && (
        <p className="text-xs text-slate-400">Main cause: {sentence(review.cause)}</p>
      )}
    </div>
  )
}
