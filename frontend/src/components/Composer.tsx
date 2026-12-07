import { useState } from 'react'
import { Button } from '../ui/Button'

interface ComposerProps {
  disabled: boolean
  streaming: boolean
  onSend: (content: string) => void
  onStop: () => void
}

export function Composer({ disabled, streaming, onSend, onStop }: ComposerProps) {
  const [value, setValue] = useState('')

  const submit = () => {
    const content = value.trim()
    if (!content || disabled || streaming) {
      return
    }
    setValue('')
    onSend(content)
  }

  return (
    <div className="border-t border-rule bg-paper px-8 py-4">
      <div className="mx-auto w-full max-w-6xl">
        <div className="grid grid-cols-12 items-end gap-3">
          <div className="col-span-12 sm:col-span-9">
            <label htmlFor="composer" className="sr-only">
              Message
            </label>
            <textarea
              id="composer"
              value={value}
              disabled={disabled}
              rows={2}
              onChange={(event) => setValue(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && !event.shiftKey) {
                  event.preventDefault()
                  submit()
                }
              }}
              placeholder={disabled ? 'Start a conversation first' : 'Message the model'}
              className="min-h-14 w-full resize-none border border-rule bg-paper px-4 py-3 text-[14px] leading-relaxed text-ink transition-colors placeholder:text-muted/70 hover:border-muted/60 focus:border-accent focus:outline-none disabled:opacity-50"
            />
          </div>

          <div className="col-span-12 sm:col-span-3">
            {streaming ? (
              <Button variant="outline" onClick={onStop} className="w-full">
                Stop
              </Button>
            ) : (
              <Button onClick={submit} disabled={disabled || !value.trim()} className="w-full">
                Send
              </Button>
            )}
          </div>
        </div>

        <p className="mt-2 font-mono text-[10px] uppercase tracking-[0.08em] text-muted">
          Enter to send · Shift + Enter for a new line
        </p>
      </div>
    </div>
  )
}
