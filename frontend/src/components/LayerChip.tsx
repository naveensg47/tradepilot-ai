/**
 * A chart layer switch drawn as a pill, like the indicator chips on TradingView. It is a checkbox
 * underneath, so keyboards and screen readers treat it as one.
 */
export function LayerChip({
  label,
  checked,
  onChange,
  colour,
}: {
  label: string
  checked: boolean
  onChange: (value: boolean) => void
  /** Colour of the dot, for lines such as EMAs. */
  colour?: string
}) {
  return (
    <label
      className={`layer-switch flex cursor-pointer items-center gap-1.5 rounded-md border px-2.5 py-1 select-none ${
        checked
          ? 'border-slate-600 bg-slate-800 text-slate-100'
          : 'border-slate-800 text-slate-500 hover:text-slate-300'
      }`}
    >
      <input
        type="checkbox"
        className="sr-only"
        checked={checked}
        onChange={(e) => onChange(e.target.checked)}
      />
      {colour && (
        <span
          aria-hidden
          className="h-2 w-2 rounded-full"
          style={{ backgroundColor: checked ? colour : '#475569' }}
        />
      )}
      {label}
    </label>
  )
}
