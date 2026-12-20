import type { ReactNode } from 'react'
import { Link } from 'react-router'

export function WorkspaceTitle({
  area,
  title,
  children,
}: {
  area: string
  title: string
  children?: ReactNode
}) {
  return (
    <header className="workspace-title">
      <div>
        <p className="eyebrow">{area}</p>
        <h1>{title}</h1>
      </div>
      {children && <div className="workspace-actions">{children}</div>}
    </header>
  )
}

export function DeskLink({ to, children }: { to: string; children: ReactNode }) {
  return (
    <Link className="desk-link" to={to}>
      {children} <span aria-hidden>↗</span>
    </Link>
  )
}

export function MixBar({
  items,
  label,
}: {
  items: { title: string; count: number; color: string }[]
  label: string
}) {
  const total = items.reduce((sum, i) => sum + i.count, 0)
  return (
    <div className="mix-bar" role="group" aria-label={label}>
      <div className="mix-track" aria-hidden>
        {items.map(
          (i) =>
            i.count > 0 && (
              <span
                key={i.title}
                style={{ background: i.color, width: (i.count / total) * 100 + '%' }}
              />
            ),
        )}
      </div>
      <div className="mix-labels">
        {items.map((i) => (
          <span key={i.title}>
            <i style={{ background: i.color }} />
            {i.title} <b>{i.count}</b>
          </span>
        ))}
      </div>
    </div>
  )
}
