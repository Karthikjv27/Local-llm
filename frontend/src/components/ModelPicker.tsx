import type { ModelView } from '../api/types'
import { gigabytes } from '../lib/format'

interface ModelPickerProps {
  models: ModelView[]
  value: string
  disabled: boolean
  onChange: (model: string) => void
}

export function ModelPicker({ models, value, disabled, onChange }: ModelPickerProps) {
  const selected = models.find((model) => model.name === value)
  const missingValue = value !== '' && !selected

  return (
    <div className="flex min-w-0 items-center gap-3">
      <label htmlFor="model-picker" className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted">
        Model
      </label>
      <select
        id="model-picker"
        value={value}
        disabled={disabled || models.length === 0}
        onChange={(event) => onChange(event.target.value)}
        className="max-w-[22rem] truncate border border-rule bg-paper px-3 py-1.5 text-[12px] text-ink transition-colors hover:border-muted/60 focus:border-accent focus:outline-none disabled:opacity-40"
      >
        {value === '' && <option value="">Select a model</option>}
        {missingValue && <option value={value}>{value} (not installed)</option>}
        {models.map((model) => (
          <option key={model.name} value={model.name}>
            {model.name}
            {model.parameterSize ? ` — ${model.parameterSize}` : ''} · {gigabytes(model.sizeBytes)}
          </option>
        ))}
      </select>

      <span className="flex shrink-0 items-center gap-1.5 text-[10px] uppercase tracking-[0.12em] text-muted">
        <span aria-hidden className={`h-1.5 w-1.5 ${selected?.running ? 'bg-accent' : 'bg-rule'}`} />
        {selected?.running ? 'loaded' : 'idle'}
      </span>
    </div>
  )
}
