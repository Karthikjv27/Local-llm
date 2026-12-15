import type { ToolCall } from '../api/types'
import { Button } from '../ui/Button'

interface ToolCallCardProps {
  call: ToolCall
  busy: boolean
  onApprove: () => void
  onDeny: () => void
}

const STATUS_LABEL: Record<ToolCall['status'], string> = {
  PENDING: 'Waiting for approval',
  APPROVED: 'Approved',
  DENIED: 'Denied',
  FAILED: 'Failed',
}

/** A command the model proposed. Nothing runs until the user approves it. */
export function ToolCallCard({ call, busy, onApprove, onDeny }: ToolCallCardProps) {
  const command = call.args && call.args.trim() ? `${call.commandId} ${call.args}` : call.commandId

  return (
    <div className="mt-3 border border-rule bg-mist p-4">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <p className="font-mono text-[10px] uppercase tracking-[0.12em] text-muted">
          Command proposal · {STATUS_LABEL[call.status]}
        </p>
        {call.destructive && (
          <span className="text-[10px] font-medium uppercase tracking-[0.12em] text-accent">Destructive</span>
        )}
      </div>

      <p className="mt-2 text-[13px] font-medium text-ink">{call.label}</p>
      <pre className="mt-1 overflow-x-auto whitespace-pre-wrap break-words font-mono text-[12px] text-ink">
        {command}
      </pre>

      {call.status === 'PENDING' && (
        <div className="mt-3 flex flex-wrap gap-2">
          <Button size="sm" onClick={onApprove} disabled={busy}>
            Approve
          </Button>
          <Button size="sm" variant="outline" onClick={onDeny} disabled={busy}>
            Deny
          </Button>
        </div>
      )}

      {call.output && (
        <div className="mt-3">
          <p className="text-[10px] uppercase tracking-[0.12em] text-muted">
            Output{call.exitCode != null ? ` · exit ${call.exitCode}` : ''}
            {call.durationMs != null ? ` · ${call.durationMs} ms` : ''}
          </p>
          <pre className="mt-1 max-h-56 overflow-auto whitespace-pre-wrap break-words border-t border-rule pt-2 font-mono text-[12px] leading-relaxed text-ink">
            {call.output}
          </pre>
        </div>
      )}

      {call.error && <p className="mt-3 border-l-2 border-accent pl-3 text-[12px] text-accent">{call.error}</p>}
    </div>
  )
}
