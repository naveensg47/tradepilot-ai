/**
 * The moments a list is filtered by (ADR-0117): from `from`, up to but not including `to`. ISO-8601
 * times; leave both out for no filter.
 */
export interface TimeRange {
  from?: string
  to?: string
}

/**
 * Adds a range to a request's query.
 *
 * @param query the query to add to
 * @param range the range
 * @returns the same query
 */
export function withRange(query: URLSearchParams, range: TimeRange): URLSearchParams {
  if (range.from) query.set('from', range.from)
  if (range.to) query.set('to', range.to)
  return query
}
