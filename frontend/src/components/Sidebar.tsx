import type { ChatSummary } from '../api/types'
import { relativeTime } from '../lib/format'
import { Button } from '../ui/Button'
import { TextInput } from '../ui/TextInput'

interface SidebarProps {
  chats: ChatSummary[]
  activeId: string | null
  open: boolean
  query: string
  onQueryChange: (query: string) => void
  onSelect: (id: string) => void
  onNew: () => void
  onDelete: (id: string) => void
  onClose: () => void
}

export function Sidebar({
  chats,
  activeId,
  open,
  query,
  onQueryChange,
  onSelect,
  onNew,
  onDelete,
  onClose,
}: SidebarProps) {
  return (
    <aside
      className={`${
        open ? 'flex' : 'hidden'
      } fixed inset-y-0 left-0 z-30 w-[85%] max-w-[19rem] flex-col border-r border-rule bg-paper md:static md:z-auto md:flex md:w-[19rem] md:max-w-none md:shrink-0`}
    >
      <header className="border-b border-rule px-6 pb-5 pt-6">
        <div className="flex items-baseline justify-between">
          <h1 className="text-[22px] font-bold leading-none tracking-[-0.03em]">LOCIE</h1>
          <span className="flex items-baseline gap-3">
            <span className="text-[10px] font-medium uppercase tracking-[0.18em] text-accent">Local</span>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close conversations"
              className="-my-2 flex h-7 w-7 items-center justify-center text-[13px] leading-none text-muted transition-colors hover:text-ink md:hidden"
            >
              ✕
            </button>
          </span>
        </div>
        <p className="mt-2 text-[11px] leading-relaxed text-muted">Local models. Local conversations.</p>
        <Button className="mt-4 w-full" onClick={onNew}>
          New chat
        </Button>
      </header>

      <div className="border-b border-rule px-6 py-3">
        <label htmlFor="chat-search" className="sr-only">
          Search conversations
        </label>
        <TextInput
          id="chat-search"
          value={query}
          onChange={(event) => onQueryChange(event.target.value)}
          placeholder="Search conversations"
          spellCheck={false}
        />
      </div>

      <div className="flex items-baseline justify-between px-6 pb-1 pt-4">
        <p className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted">Conversations</p>
        <span className="font-mono text-[10px] tabular-nums text-muted">{chats.length}</span>
      </div>

      <nav className="min-h-0 flex-1 overflow-y-auto">
        {chats.length === 0 && (
          <p className="px-6 py-8 text-[12px] leading-relaxed text-muted">
            {query ? 'No conversation matches that search.' : 'No conversations yet.'}
          </p>
        )}

        {chats.map((chat) => {
          const active = chat.id === activeId
          return (
            <div
              key={chat.id}
              className={`group flex items-stretch border-b border-rule transition-colors ${
                active ? 'bg-mist' : 'hover:bg-mist'
              }`}
            >
              <span aria-hidden className={`w-[2px] shrink-0 ${active ? 'bg-accent' : 'bg-transparent'}`} />

              <button type="button" onClick={() => onSelect(chat.id)} className="min-w-0 flex-1 px-5 py-3 text-left">
                <span className="block truncate text-[13px] font-medium text-ink">{chat.title}</span>
                <span className="mt-1 block truncate font-mono text-[10px] uppercase tracking-[0.06em] text-muted">
                  {chat.model} · {relativeTime(chat.updatedAt)}
                </span>
              </button>

              <button
                type="button"
                onClick={() => onDelete(chat.id)}
                title="Delete conversation"
                aria-label={`Delete ${chat.title}`}
                className="shrink-0 px-3 text-[13px] text-muted opacity-0 transition-colors hover:text-accent focus:opacity-100 group-hover:opacity-100"
              >
                ✕
              </button>
            </div>
          )
        })}
      </nav>
    </aside>
  )
}
