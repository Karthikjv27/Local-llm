import type { MessageView } from '../api/types'
import { clockTime, duration } from '../lib/format'
import { Button } from '../ui/Button'
import { MarkdownText } from './MarkdownText'

interface MessageRowProps {
  message: MessageView
  canRegenerate?: boolean
  onRegenerate?: () => void
}

/**
 * One turn as an editorial row: a narrow label column, the reply, and a small action column.
 * No bubbles: hierarchy comes from the rules and the grid, not from surfaces.
 */
export function MessageRow({ message, canRegenerate = false, onRegenerate }: MessageRowProps) {
  const isUser = message.role === 'USER'

  // A pure tool-proposal turn stores an empty reply; it has no row of its own.
  if (!isUser && !message.content && !message.error && !message.cancelled) {
    return null
  }

  const hasMetrics =
    !isUser && (message.completionTokens != null || message.tokensPerSec != null || message.latencyMs != null)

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
      </div>

      <div className="col-span-12 sm:col-span-2 sm:text-right">
        {canRegenerate && onRegenerate && (
          <Button variant="ghost" size="sm" onClick={onRegenerate} className="px-0">
            Regenerate
          </Button>
        )}
      </div>
    </article>
  )
}
