import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { BROKERS, type Broker } from '../lib/brokers'
import { BrokerMark } from './BrokerMark'

/**
 * Names the open broker account in the top bar and switches to another one (ADR-0196). Closes on
 * Escape, on a click outside and after a choice.
 */
export function BrokerSwitcher({ current }: { current: Broker }) {
  const [open, setOpen] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  const button = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    if (!open) {
      return
    }
    const outside = (e: PointerEvent) => {
      if (!root.current?.contains(e.target as Node)) {
        setOpen(false)
      }
    }
    document.addEventListener('pointerdown', outside)
    return () => document.removeEventListener('pointerdown', outside)
  }, [open])
  return (
    <div
      ref={root}
      className="broker-switcher"
      onKeyDown={(e) => {
        if (e.key === 'Escape' && open) {
          setOpen(false)
          button.current?.focus()
        }
      }}
    >
      <button
        ref={button}
        type="button"
        aria-label={`Broker account: ${current.name}. Switch account`}
        aria-expanded={open}
        aria-controls="broker-panel"
        onClick={() => setOpen(!open)}
      >
        <BrokerMark broker={current} />
        {current.shortName}
        <svg aria-hidden viewBox="0 0 12 12" className="size-3" fill="none" stroke="currentColor">
          <path d="M3 4.5l3 3 3-3" strokeWidth={1.6} strokeLinecap="round" />
        </svg>
      </button>
      {open && (
        <nav
          id="broker-panel"
          aria-label="Broker accounts"
          className="absolute top-full left-0 z-40 mt-2 w-64 rounded-xl border border-slate-700 bg-slate-900 p-1.5 text-sm shadow-xl shadow-black/40"
        >
          {BROKERS.map((broker) => (
            <Link
              key={broker.id}
              to={broker.home}
              aria-current={broker === current ? 'true' : undefined}
              onClick={() => setOpen(false)}
              className={`flex items-center gap-3 rounded-lg px-3 py-2 hover:bg-slate-800 ${
                broker === current ? 'bg-slate-800/60' : ''
              }`}
            >
              <BrokerMark broker={broker} />
              <span>
                <span className="block font-medium text-slate-100">{broker.name}</span>
                <span className="block text-xs text-slate-400">{broker.trades}</span>
              </span>
            </Link>
          ))}
        </nav>
      )}
    </div>
  )
}
