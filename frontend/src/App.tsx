import { useCallback, useEffect, useState } from 'react'
import { api } from './api/client'
import type { ChatDetail, ChatSummary, ModelView } from './api/types'
import { ChatView } from './components/ChatView'
import { Composer } from './components/Composer'
import { ModelPicker } from './components/ModelPicker'
import { Sidebar } from './components/Sidebar'
import { useChatStream } from './hooks/useChatStream'

const PREFERRED_MODEL = 'qwen2.5-coder:3b'

export default function App() {
  const [chats, setChats] = useState<ChatSummary[]>([])
  const [models, setModels] = useState<ModelView[]>([])
  const [activeId, setActiveId] = useState<string | null>(null)
  const [detail, setDetail] = useState<ChatDetail | null>(null)
  const [query, setQuery] = useState('')
  const [banner, setBanner] = useState<string | null>(null)

  const { streaming, text, error, send, regenerate, stop, dismissError } = useChatStream()

  const loadModels = useCallback(async () => {
    try {
      setModels(await api.models())
    } catch {
      // the chats request surfaces the connectivity banner
    }
  }, [])

  const loadChats = useCallback(async (search: string) => {
    try {
      setChats(await api.chats(search))
    } catch (cause) {
      setBanner(cause instanceof Error ? cause.message : 'Could not load chats')
    }
  }, [])

  useEffect(() => {
    void loadChats(query)
  }, [query, loadChats])

  useEffect(() => {
    void loadModels()
  }, [loadModels])

  const openChat = useCallback(async (id: string) => {
    setActiveId(id)
    try {
      setDetail(await api.chat(id))
    } catch (cause) {
      setBanner(cause instanceof Error ? cause.message : 'Could not open chat')
    }
  }, [])

  const startChat = useCallback(async () => {
    const model = models.find((candidate) => candidate.name === PREFERRED_MODEL)?.name ?? models[0]?.name
    if (!model) {
      setBanner('No Ollama models found — pull one first.')
      return
    }
    try {
      const chat = await api.createChat(model)
      setDetail(chat)
      setActiveId(chat.id)
      await loadChats(query)
    } catch (cause) {
      setBanner(cause instanceof Error ? cause.message : 'Could not create chat')
    }
  }, [models, query, loadChats])

  const removeChat = useCallback(
    async (id: string) => {
      try {
        await api.deleteChat(id)
        if (activeId === id) {
          setDetail(null)
          setActiveId(null)
        }
        await loadChats(query)
      } catch (cause) {
        setBanner(cause instanceof Error ? cause.message : 'Could not delete chat')
      }
    },
    [activeId, query, loadChats],
  )

  const changeModel = useCallback(
    async (model: string) => {
      if (!detail || model === detail.model) {
        return
      }
      try {
        setDetail(await api.updateChat(detail.id, { model }))
        await loadChats(query)
      } catch (cause) {
        setBanner(cause instanceof Error ? cause.message : 'Could not switch model')
      }
    },
    [detail, query, loadChats],
  )

  const sendMessage = useCallback(
    async (content: string) => {
      if (!detail || streaming) {
        return
      }
      const chatId = detail.id

      setDetail((current) =>
        current && current.id === chatId
          ? {
              ...current,
              messages: [
                ...current.messages,
                {
                  id: `local-${Date.now()}`,
                  role: 'USER',
                  content,
                  model: null,
                  promptTokens: null,
                  completionTokens: null,
                  latencyMs: null,
                  tokensPerSec: null,
                  error: null,
                  cancelled: false,
                  createdAt: new Date().toISOString(),
                },
              ],
            }
          : current,
      )

      await send(chatId, content, {
        onDone: (message) => {
          setDetail((current) =>
            current && current.id === chatId ? { ...current, messages: [...current.messages, message] } : current,
          )
          void loadChats(query)
          void loadModels()
          // the first reply renames the chat server-side; pick up the new title
          void api
            .chat(chatId)
            .then((fresh) => setDetail((current) => (current && current.id === chatId ? fresh : current)))
            .catch(() => undefined)
        },
      })
    },
    [detail, streaming, send, query, loadChats, loadModels],
  )

  const regenerateLast = useCallback(async () => {
    if (!detail || streaming) {
      return
    }
    const chatId = detail.id

    // drop the reply locally so the new one streams into its place
    setDetail((current) => {
      if (!current || current.id !== chatId) {
        return current
      }
      const messages = [...current.messages]
      while (messages.length > 0 && messages[messages.length - 1].role === 'ASSISTANT') {
        messages.pop()
      }
      return { ...current, messages }
    })

    await regenerate(chatId, {
      onDone: (message) => {
        setDetail((current) =>
          current && current.id === chatId ? { ...current, messages: [...current.messages, message] } : current,
        )
        void loadChats(query)
        void loadModels()
      },
    })
  }, [detail, streaming, regenerate, query, loadChats, loadModels])

  /**
   * Stop asks the server to end the generation, then aborts the fetch. The server persists the
   * partial reply either way, so the chat is re-read a moment later to show what was kept.
   */
  const stopStreaming = useCallback(() => {
    const chatId = detail?.id
    if (!chatId) {
      stop()
      return
    }
    void api.stopChat(chatId).catch(() => undefined)
    stop()
    window.setTimeout(() => {
      void api
        .chat(chatId)
        .then((fresh) => setDetail((current) => (current && current.id === chatId ? fresh : current)))
        .catch(() => undefined)
    }, 400)
  }, [detail, stop])

  const problem = banner ?? error

  return (
    <div className="flex h-full min-h-0 bg-paper text-ink">
      <Sidebar
        chats={chats}
        activeId={activeId}
        query={query}
        onQueryChange={setQuery}
        onSelect={openChat}
        onNew={startChat}
        onDelete={removeChat}
      />

      <main className="flex min-w-0 flex-1 flex-col">
        <header className="border-b border-rule px-8 py-5">
          <div className="mx-auto flex max-w-6xl flex-wrap items-end justify-between gap-x-6 gap-y-3">
            <div className="min-w-0">
              <p className="text-[10px] font-medium uppercase tracking-[0.18em] text-accent">Conversation</p>
              <h2 className="mt-1 truncate text-[20px] font-bold leading-tight tracking-[-0.02em]">
                {detail?.title ?? 'No conversation open'}
              </h2>
            </div>

            <div className="flex min-w-0 flex-wrap items-center gap-x-5 gap-y-2">
              <ModelPicker
                models={models}
                value={detail?.model ?? ''}
                disabled={!detail || streaming}
                onChange={changeModel}
              />
              {detail && (
                <span className="font-mono text-[10px] uppercase tracking-[0.08em] text-muted">
                  {detail.messages.length} messages
                </span>
              )}
            </div>
          </div>
        </header>

        {problem && (
          <div role="alert" className="flex items-start justify-between gap-4 border-b border-accent bg-mist px-8 py-2.5">
            <span className="min-w-0 break-words text-[12px] leading-relaxed text-accent">{problem}</span>
            <button
              type="button"
              onClick={() => {
                setBanner(null)
                dismissError()
              }}
              className="shrink-0 text-[10px] uppercase tracking-[0.12em] text-accent hover:underline"
            >
              Dismiss
            </button>
          </div>
        )}

        <ChatView
          detail={detail}
          streaming={streaming}
          streamText={text}
          onStart={startChat}
          onRegenerate={regenerateLast}
        />

        <Composer disabled={!detail} streaming={streaming} onSend={sendMessage} onStop={stopStreaming} />
      </main>
    </div>
  )
}
