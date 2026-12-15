import { useEffect, useState } from 'react'
import type { MessageView, ToolCall } from '../api/types'
import { clockTime, duration } from '../lib/format'
import { Button } from '../ui/Button'
import { MarkdownText } from './MarkdownText'
import { ToolCallCard } from './ToolCallCard'

interface MessageRowProps {
  message: MessageView
  toolCalls?: ToolCall[]
  canRegenerate?: boolean
  onRegenerate?: () => void
  toolsBusy?: boolean
  onApproveTool?: (call: ToolCall) => void
  onDenyTool?: (call: ToolCall) => void
}

/**
 * One turn as an editorial row: a narrow label column, the reply, and a small action column.
 * No bubbles: hierarchy comes from the rules and the grid, not from surfaces.
 */
export function MessageRow({
  message,
  toolCalls = [],
  canRegenerate = false,
  onRegenerate,
  toolsBusy = false,
  onApproveTool,
  onDenyTool,
}: MessageRowProps) {
  const isUser = message.role === 'USER'
  const [speaking, setSpeaking] = useState(false)
  const canSpeak = !isUser && Boolean(message.content) && typeof window !== 'undefined' && 'speechSynthesis' in window

  // Stop any read-aloud when the row goes away or the chat changes.
  useEffect(() => () => window.speechSynthesis?.cancel(), [])

  // A pure tool-proposal turn stores an empty reply; the tool card below is its whole content.
  if (!isUser && !message.content && !message.error && !message.cancelled && toolCalls.length === 0) {
    return null
  }

  const hasMetrics =
    !isUser && (message.completionTokens != null || message.tokensPerSec != null || message.latencyMs != null)
  const sources = message.sources ?? []

  const toggleSpeech = () => {
    if (speaking) {
      window.speechSynthesis.cancel()
      setSpeaking(false)
      return
    }
    const utterance = new SpeechSynthesisUtterance(message.content)
    utterance.lang = navigator.language || 'en-US'
    utterance.onend = () => setSpeaking(false)
    utterance.onerror = () => setSpeaking(false)
    window.speechSynthesis.cancel()
    window.speechSynthesis.speak(utterance)
    setSpeaking(true)
  }

  return (
    <article className="grid grid-cols-12 gap-x-6 gap-y-2 border-t border-rule py-6">
      <div className="col-span-12 flex items-baseline gap-2 sm:col-span-2 sm:block">
        <p className={`text-[10px] font-medium uppercase tracking-[0.18em] ${isUser ? 'text-muted' : 'text-accent'}`}>
          {isUser ? 'You' : 'Locie'}
        </p>
        <p className="font-mono text-[10px] tabular-nums text-muted sm:mt-1">{clockTime(message.createdAt)}</p>
      </div>

      <div className="col-span-12 min-w-0 sm:col-span-8">
        {isUser ? (
          <p className="whitespace-pre-wrap break-words text-[15px] leading-relaxed">{message.content}</p>
        ) : message.content ? (
          <MarkdownText text={message.content} />
        ) : (
          <p className="text-[15px] text-muted">…</p>
        )}

        {message.error && (
          <p className="mt-3 border-l-2 border-accent pl-3 text-[12px] leading-relaxed text-accent">{message.error}</p>
        )}
        {message.cancelled && (
          <p className="mt-3 text-[10px] uppercase tracking-[0.18em] text-muted">stopped</p>
        )}

        {sources.length > 0 && (
          <div className="mt-3 border-t border-rule pt-2">
            <p className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted">Sources</p>
            <ul className="mt-1 space-y-1 text-[12px]">
              {sources.map((source, index) => {
                const isWeb = /^https?:\/\//i.test(source.path)
                return (
                  <li key={`${source.path}-${source.ordinal}-${index}`} className="truncate">
                    <span className="font-mono text-[10px] text-muted">[{index + 1}]</span>{' '}
                    {isWeb ? (
                      <a
                        href={source.path}
                        target="_blank"
                        rel="noreferrer noopener"
                        className="text-accent underline underline-offset-2"
                      >
                        {source.path}
                      </a>
                    ) : (
                      <span className="text-muted" title={source.path}>
                        {source.path.split(/[\\/]/).pop()}
                      </span>
                    )}
                  </li>
                )
              })}
            </ul>
          </div>
        )}

        {hasMetrics && (
          <p className="mt-3 font-mono text-[10px] uppercase tracking-[0.06em] text-muted">
            {[
              message.completionTokens != null ? `${message.completionTokens} tok` : null,
              message.tokensPerSec != null ? `${message.tokensPerSec} tok/s` : null,
              message.latencyMs != null ? duration(message.latencyMs) : null,
            ]
              .filter(Boolean)
              .join(' / ')}
          </p>
        )}

        {toolCalls.map((call) => (
          <ToolCallCard
            key={call.id}
            call={call}
            busy={toolsBusy}
            onApprove={() => onApproveTool?.(call)}
            onDeny={() => onDenyTool?.(call)}
          />
        ))}
      </div>

      <div className="col-span-12 flex flex-wrap gap-3 sm:col-span-2 sm:flex-col sm:items-end sm:gap-1 sm:text-right">
        {canRegenerate && onRegenerate && (
          <Button variant="ghost" size="sm" onClick={onRegenerate} className="px-0">
            Regenerate
          </Button>
        )}
        {canSpeak && (
          <Button variant="ghost" size="sm" onClick={toggleSpeech} className="px-0">
            {speaking ? 'Stop audio' : 'Listen'}
          </Button>
        )}
      </div>
    </article>
  )
}
