import { useEffect, useRef } from 'react'
import type { ChatDetail, ToolCall } from '../api/types'
import { Button } from '../ui/Button'
import { MarkdownText } from './MarkdownText'
import { MessageRow } from './MessageRow'

interface ChatViewProps {
  detail: ChatDetail | null
  streaming: boolean
  streamText: string
  toolsBusy: boolean
  onStart: () => void
  onRegenerate: () => void
  onApproveTool: (call: ToolCall) => void
  onDenyTool: (call: ToolCall) => void
}

export function ChatView({
  detail,
  streaming,
  streamText,
  toolsBusy,
  onStart,
  onRegenerate,
  onApproveTool,
  onDenyTool,
}: ChatViewProps) {
  const bottom = useRef<HTMLDivElement>(null)

  useEffect(() => {
    bottom.current?.scrollIntoView({ block: 'end' })
  }, [detail?.messages.length, streamText])

  if (!detail) {
    return (
      <div className="flex min-h-0 flex-1 items-center overflow-y-auto">
        <div className="mx-auto w-full max-w-6xl px-5 py-10 sm:px-8 sm:py-16">
          <div className="grid grid-cols-12 gap-x-6 gap-y-6 border-t border-rule pt-8">
            <p className="col-span-12 text-[10px] font-medium uppercase tracking-[0.18em] text-accent md:col-span-2">
              Empty
            </p>
            <div className="col-span-12 md:col-span-8">
              <h2 className="max-w-xl text-[clamp(2rem,4vw,3.25rem)] font-bold leading-[1.05] tracking-[-0.03em]">
                No conversation open.
              </h2>
              <p className="mt-5 max-w-md text-[15px] leading-relaxed text-muted">
                Choose a conversation on the left, or start a new one. Replies stream token by token from a model
                running on this machine.
              </p>
              <Button className="mt-7" onClick={onStart}>
                Start a conversation
              </Button>
            </div>
          </div>
        </div>
      </div>
    )
  }

  const lastIndex = detail.messages.length - 1
  const toolCalls = detail.toolCalls ?? []

  return (
    <div className="min-h-0 flex-1 overflow-y-auto">
      <div className="mx-auto w-full max-w-6xl px-5 sm:px-8">
        {detail.messages.length === 0 && !streaming && (
          <p className="border-t border-rule py-10 text-[13px] leading-relaxed text-muted">
            This conversation is empty. Write the first message below.
          </p>
        )}

        {detail.messages.map((message, index) => (
          <MessageRow
            key={message.id}
            message={message}
            toolCalls={toolCalls.filter((call) => call.messageId === message.id)}
            canRegenerate={!streaming && !toolsBusy && message.role === 'ASSISTANT' && index === lastIndex}
            onRegenerate={onRegenerate}
            toolsBusy={streaming || toolsBusy}
            onApproveTool={onApproveTool}
            onDenyTool={onDenyTool}
          />
        ))}

        {streaming && (
          <article className="grid grid-cols-12 gap-x-6 gap-y-2 border-t border-rule py-6">
            <div className="col-span-12 sm:col-span-2">
              <p className="text-[10px] font-medium uppercase tracking-[0.18em] text-accent">Locie</p>
              <p className="mt-1 flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-[0.08em] text-muted">
                <span aria-hidden className="h-1.5 w-1.5 bg-accent motion-safe:animate-pulse" />
                generating
              </p>
            </div>
            <div className="col-span-12 min-w-0 sm:col-span-8">
              {streamText ? <MarkdownText text={streamText} /> : <p className="text-[15px] text-muted">Thinking…</p>}
            </div>
          </article>
        )}

        <div ref={bottom} className="h-6" />
      </div>
    </div>
  )
}
