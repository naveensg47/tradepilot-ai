import type { MouseEvent } from 'react'
import { useNavigate } from 'react-router'

/** What a clickable row needs: spread it on the row and add the classes to the row's own. */
export interface OpenOnClick {
  onClick: (event: MouseEvent<HTMLElement>) => void
}

/** Things inside a row that have their own click, so the row must leave them alone. */
const OWN_CLICK = 'a, button, input, select, textarea, label, summary, form'

/** The look of a row that opens something: a hand and a light tint under the pointer. */
export const OPENS_CLASS = 'cursor-pointer hover:bg-slate-800/40'

/**
 * Makes a whole row open a page (ADR-0171). Clicks on a button or link inside the row keep their own
 * meaning, and marking text does not open anything. With Ctrl or Cmd held the page opens in a new
 * tab, like a link. The row must also hold a real link to the same page, for the keyboard and for
 * screen readers.
 *
 * @returns a function from an address to the props of the row
 */
export function useOpenOnClick(): (to: string) => OpenOnClick {
  const navigate = useNavigate()
  return (to) => ({
    onClick: (event) => {
      if (event.defaultPrevented || (event.target as Element).closest(OWN_CLICK)) return
      if (window.getSelection()?.toString()) return
      if (event.metaKey || event.ctrlKey) {
        window.open(to, '_blank', 'noopener')
        return
      }
      void navigate(to)
    },
  })
}
