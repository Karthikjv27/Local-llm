import { useCallback, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { useSpeechRecognition } from '../hooks/useSpeechRecognition'
import { Button } from '../ui/Button'

interface ComposerProps {
  disabled: boolean
  streaming: boolean
  uploading: boolean
  useDocuments: boolean
  webSearch: boolean
  useTools: boolean
  onUseDocumentsChange: (value: boolean) => void
  onWebSearchChange: (value: boolean) => void
  onUseToolsChange: (value: boolean) => void
  onSend: (content: string) => void
  onStop: () => void
  onAttach: (file: File) => void
}

const ACCEPTED_FILES =
  '.txt,.md,.markdown,.csv,.json,.xml,.yaml,.yml,.html,.css,.js,.ts,.tsx,.py,.java,.sql,.log,.pdf,.docx'

function Toggle({
  active,
  disabled,
  onClick,
  children,
}: {
  active: boolean
  disabled: boolean
  onClick: () => void
  children: ReactNode
}) {
  return (
    <button
      type="button"
      aria-pressed={active}
      disabled={disabled}
      onClick={onClick}
      className={`border px-2 py-1 text-[10px] font-medium uppercase tracking-[0.12em] transition-colors disabled:cursor-not-allowed disabled:opacity-40 ${
        active ? 'border-accent text-accent' : 'border-rule text-muted hover:border-muted/60 hover:text-ink'
      }`}
    >
      {children}
    </button>
  )
}

export function Composer({
  disabled,
  streaming,
  uploading,
  useDocuments,
  webSearch,
  useTools,
  onUseDocumentsChange,
  onWebSearchChange,
  onUseToolsChange,
  onSend,
  onStop,
  onAttach,
}: ComposerProps) {
  const [value, setValue] = useState('')
  const fileInput = useRef<HTMLInputElement>(null)

  const appendTranscript = useCallback((spoken: string) => {
    setValue((current) => (current.trim() ? `${current.trimEnd()} ${spoken}` : spoken))
  }, [])
  const { supported, listening, error: speechError, toggle } = useSpeechRecognition(appendTranscript)

  const submit = () => {
    const content = value.trim()
    if (!content || disabled || streaming) {
      return
    }
    setValue('')
    onSend(content)
  }

  return (
    <div className="border-t border-rule bg-paper px-5 py-4 sm:px-8">
      <div className="mx-auto w-full max-w-6xl">
        <div className="mb-2 flex flex-wrap items-center gap-2">
          <Toggle active={useDocuments} disabled={disabled} onClick={() => onUseDocumentsChange(!useDocuments)}>
            Documents
          </Toggle>
          <Toggle active={webSearch} disabled={disabled} onClick={() => onWebSearchChange(!webSearch)}>
            Web
          </Toggle>
          <Toggle active={useTools} disabled={disabled} onClick={() => onUseToolsChange(!useTools)}>
            Tools
          </Toggle>

          <span className="flex-1" />

          {supported && (
            <Button
              variant={listening ? 'solid' : 'outline'}
              size="sm"
              onClick={toggle}
              disabled={disabled || streaming}
              aria-pressed={listening}
            >
              {listening ? 'Stop mic' : 'Speak'}
            </Button>
          )}
          <Button
            variant="outline"
            size="sm"
            onClick={() => fileInput.current?.click()}
            disabled={disabled || uploading}
          >
            {uploading ? 'Uploading…' : 'Attach'}
          </Button>
          <input
            ref={fileInput}
            type="file"
            accept={ACCEPTED_FILES}
            className="hidden"
            onChange={(event) => {
              const file = event.target.files?.[0]
              if (file) {
                onAttach(file)
              }
              event.target.value = ''
            }}
          />
        </div>

        <div className="grid grid-cols-12 items-end gap-3">
          <div className="col-span-9">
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

          <div className="col-span-3">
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

        <div className="mt-2 flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
          <p className="font-mono text-[10px] uppercase tracking-[0.08em] text-muted">
            Enter to send · Shift + Enter for a new line
          </p>
          {speechError && <p className="text-[11px] text-accent">{speechError}</p>}
        </div>
      </div>
    </div>
  )
}
