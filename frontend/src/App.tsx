import { useCallback, useEffect, useState } from 'react'
import { api } from './api/client'
import type {
  AuthStatus,
  ChatDetail,
  ChatSummary,
  ModelView,
  RagDocument,
  RagIndexResult,
  SearchStatus,
  SettingsPatch,
  ToolCall,
  UserSettings,
} from './api/types'
import { AuthScreen } from './components/AuthScreen'
import { ChatView } from './components/ChatView'
import { Composer } from './components/Composer'
import { ModelPicker } from './components/ModelPicker'
import { SettingsPanel } from './components/SettingsPanel'
import { Sidebar } from './components/Sidebar'
import { useChatStream } from './hooks/useChatStream'
import { applyTheme, storedTheme, watchSystemTheme } from './lib/theme'
import { Button } from './ui/Button'

const PREFERRED_MODEL = 'qwen2.5-coder:3b'

type Phase = 'loading' | 'setup' | 'login' | 'ready'

export default function App() {
  const [phase, setPhase] = useState<Phase>('loading')
  const [username, setUsername] = useState<string | null>(null)
  const [settings, setSettings] = useState<UserSettings | null>(null)
  const [searchStatus, setSearchStatus] = useState<SearchStatus | null>(null)
  const [documents, setDocuments] = useState<RagDocument[]>([])
  const [chats, setChats] = useState<ChatSummary[]>([])
  const [models, setModels] = useState<ModelView[]>([])
  const [activeId, setActiveId] = useState<string | null>(null)
  const [detail, setDetail] = useState<ChatDetail | null>(null)
  const [query, setQuery] = useState('')
  const [banner, setBanner] = useState<string | null>(null)
  const [chatsOpen, setChatsOpen] = useState(false)
  const [settingsOpen, setSettingsOpen] = useState(false)
  const [uploading, setUploading] = useState(false)
  const [toolBusy, setToolBusy] = useState(false)
  const [useDocuments, setUseDocuments] = useState(true)
  const [webSearch, setWebSearch] = useState(false)
  const [useTools, setUseTools] = useState(false)

  const { streaming, text, error, send, regenerate, continueTool, stop, dismissError } = useChatStream()

  const loadChats = useCallback(async (search: string) => {
    try {
      setChats(await api.chats(search))
    } catch (cause) {
      setBanner(cause instanceof Error ? cause.message : 'Could not load chats')
    }
  }, [])

  const loadModels = useCallback(async () => {
    try {
      setModels(await api.models())
    } catch {
      // the chats request surfaces the connectivity banner
    }
  }, [])

  const loadWorkspace = useCallback(async () => {
    const [settingsResult, modelsResult, chatsResult, documentsResult] = await Promise.allSettled([
      api.settings.get(),
      api.models(),
      api.chats(''),
      api.documents(),
    ])
    if (settingsResult.status === 'fulfilled') {
      setSettings(settingsResult.value)
      applyTheme(settingsResult.value.theme)
      setUseDocuments(settingsResult.value.documentsEnabled)
      setWebSearch(settingsResult.value.webSearchEnabled)
      setUseTools(settingsResult.value.toolsEnabled)
    }
    if (modelsResult.status === 'fulfilled') {
      setModels(modelsResult.value)
    }
    if (chatsResult.status === 'fulfilled') {
      setChats(chatsResult.value)
    } else {
      setBanner('Could not load chats')
    }
    if (documentsResult.status === 'fulfilled') {
      setDocuments(documentsResult.value)
    }
    api.searchStatus().then(setSearchStatus).catch(() => setSearchStatus(null))
  }, [])

  // First boot: apply the cached theme before anything else, then ask the server who we are.
  useEffect(() => {
    const unwatch = watchSystemTheme()
    applyTheme(storedTheme())
    let cancelled = false
    api.auth
      .me()
      .then(async (status) => {
        if (cancelled) {
          return
        }
        if (status.authenticated) {
          setUsername(status.username)
          await loadWorkspace()
          if (!cancelled) {
            setPhase('ready')
          }
        } else {
          setPhase(status.setupRequired ? 'setup' : 'login')
        }
      })
      .catch(() => {
        if (!cancelled) {
          setPhase('login')
        }
      })
    return () => {
      cancelled = true
      unwatch()
    }
  }, [loadWorkspace])

  useEffect(() => {
    if (phase !== 'ready') {
      return
    }
    void loadChats(query)
  }, [phase, query, loadChats])

  useEffect(() => {
    if (phase === 'ready') {
      void loadModels()
    }
  }, [phase, loadModels])

  const onSignedIn = useCallback(
    async (status: AuthStatus) => {
      setUsername(status.username)
      setBanner(null)
      await loadWorkspace()
      setPhase('ready')
    },
    [loadWorkspace],
  )

  const refreshChat = useCallback(
    async (chatId: string) => {
      try {
        const fresh = await api.chat(chatId)
        setDetail((current) => (current && current.id === chatId ? fresh : current))
        await loadChats(query)
      } catch {
        // the banner already reports connectivity problems
      }
    },
    [query, loadChats],
  )

  const openChat = useCallback(async (id: string) => {
    setActiveId(id)
    try {
      setDetail(await api.chat(id))
    } catch (cause) {
      setBanner(cause instanceof Error ? cause.message : 'Could not open chat')
    }
  }, [])

  const startChat = useCallback(async () => {
    const preferred =
      settings?.defaultModel && models.some((candidate) => candidate.name === settings.defaultModel)
        ? settings.defaultModel
        : undefined
    const model = preferred ?? models.find((candidate) => candidate.name === PREFERRED_MODEL)?.name ?? models[0]?.name
    if (!model) {
      setBanner('No Ollama models found — pull one first.')
      return
    }
    try {
      const chat = await api.createChat(model, settings?.systemPrompt ?? undefined)
      setDetail(chat)
      setActiveId(chat.id)
      setChatsOpen(false)
      await loadChats(query)
    } catch (cause) {
      setBanner(cause instanceof Error ? cause.message : 'Could not create chat')
    }
  }, [models, settings, query, loadChats])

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
      const options = { useDocuments, webSearch, useTools }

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
                  sources: [],
                  createdAt: new Date().toISOString(),
                },
              ],
            }
          : current,
      )

      await send(chatId, content, options, {
        onDone: (message) => {
          setDetail((current) =>
            current && current.id === chatId ? { ...current, messages: [...current.messages, message] } : current,
          )
          void loadModels()
          // Re-read the chat: the first reply renames it, and a tool proposal adds its card.
          void refreshChat(chatId)
        },
      })
    },
    [detail, streaming, useDocuments, webSearch, useTools, send, refreshChat, loadModels],
  )

  const regenerateLast = useCallback(async () => {
    if (!detail || streaming) {
      return
    }
    const chatId = detail.id
    const options = { useDocuments, webSearch, useTools }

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

    await regenerate(chatId, options, {
      onDone: (message) => {
        setDetail((current) =>
          current && current.id === chatId ? { ...current, messages: [...current.messages, message] } : current,
        )
        void loadModels()
        void refreshChat(chatId)
      },
    })
  }, [detail, streaming, useDocuments, webSearch, useTools, regenerate, refreshChat, loadModels])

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
      void refreshChat(chatId)
    }, 400)
  }, [detail, stop, refreshChat])

  /** Approve or deny a proposed command, then stream the model's answer to the outcome. */
  const decideTool = useCallback(
    async (call: ToolCall, approve: boolean) => {
      if (!detail || streaming || toolBusy) {
        return
      }
      const chatId = detail.id
      setToolBusy(true)
      setBanner(null)
      try {
        if (approve) {
          await api.approveToolCall(chatId, call.id)
        } else {
          await api.denyToolCall(chatId, call.id)
        }
        await refreshChat(chatId)
        await continueTool(chatId, call.id, {
          onDone: (message) => {
            setDetail((current) =>
              current && current.id === chatId ? { ...current, messages: [...current.messages, message] } : current,
            )
            void loadModels()
            void refreshChat(chatId)
          },
        })
      } catch (cause) {
        setBanner(cause instanceof Error ? cause.message : 'Could not complete the command step')
        void refreshChat(chatId)
      } finally {
        setToolBusy(false)
      }
    },
    [detail, streaming, toolBusy, refreshChat, continueTool, loadModels],
  )

  const uploadFile = useCallback(async (file: File): Promise<RagDocument> => {
    setUploading(true)
    setBanner(null)
    try {
      const document = await api.uploadDocument(file)
      setDocuments(await api.documents())
      return document
    } catch (cause) {
      const message = cause instanceof Error ? cause.message : 'Could not upload the file'
      setBanner(message)
      throw new Error(message)
    } finally {
      setUploading(false)
    }
  }, [])

  const deleteDocument = useCallback(async (id: string) => {
    await api.deleteDocument(id)
    setDocuments(await api.documents())
  }, [])

  const indexFolder = useCallback(async (path: string): Promise<RagIndexResult> => {
    const result = await api.indexFolder(path)
    setDocuments(result.documents)
    return result
  }, [])

  const saveSettings = useCallback(async (patch: SettingsPatch) => {
    const updated = await api.settings.update(patch)
    setSettings(updated)
    applyTheme(updated.theme)
    setUseDocuments(updated.documentsEnabled)
    setWebSearch(updated.webSearchEnabled)
    setUseTools(updated.toolsEnabled)
  }, [])

  const closeSettings = useCallback(() => {
    setSettingsOpen(false)
    if (settings) {
      applyTheme(settings.theme)
    }
  }, [settings])

  const logout = useCallback(async () => {
    try {
      await api.auth.logout()
    } catch {
      // the session may already be gone
    }
    setSettingsOpen(false)
    setDetail(null)
    setActiveId(null)
    setChats([])
    setDocuments([])
    setSettings(null)
    setSearchStatus(null)
    setUsername(null)
    setBanner(null)
    setPhase('login')
  }, [])

  const exportChat = useCallback(
    async (format: 'markdown' | 'json') => {
      if (!detail) {
        return
      }
      try {
        await api.exportChat(detail.id, format)
      } catch (cause) {
        setBanner(cause instanceof Error ? cause.message : 'Could not export the chat')
      }
    },
    [detail],
  )

  if (phase === 'loading') {
    return (
      <div className="flex h-full items-center justify-center bg-paper text-ink">
        <p className="font-mono text-[10px] uppercase tracking-[0.18em] text-muted">Loading…</p>
      </div>
    )
  }

  if (phase === 'setup' || phase === 'login') {
    return <AuthScreen mode={phase} onSuccess={(status) => void onSignedIn(status)} />
  }

  const problem = banner ?? error

  return (
    <div className="flex h-full min-h-0 flex-col overflow-hidden bg-paper text-ink md:flex-row">
      {chatsOpen && (
        <button
          type="button"
          aria-label="Close conversations"
          onClick={() => setChatsOpen(false)}
          className="fixed inset-0 z-20 bg-ink/20 md:hidden"
        />
      )}

      <Sidebar
        chats={chats}
        activeId={activeId}
        open={chatsOpen}
        query={query}
        onQueryChange={setQuery}
        onSelect={(id) => {
          setChatsOpen(false)
          void openChat(id)
        }}
        onNew={() => {
          setChatsOpen(false)
          void startChat()
        }}
        onDelete={removeChat}
        onClose={() => setChatsOpen(false)}
      />

      <main className="flex min-h-0 min-w-0 flex-1 flex-col">
        <header className="border-b border-rule px-5 py-4 sm:px-8 sm:py-5">
          <div className="mx-auto flex max-w-6xl flex-wrap items-end justify-between gap-x-6 gap-y-3">
            <div className="min-w-0">
              <Button variant="outline" size="sm" className="mb-3 md:hidden" onClick={() => setChatsOpen(true)}>
                Chats
              </Button>
              <p className="text-[10px] font-medium uppercase tracking-[0.18em] text-accent">Conversation</p>
              <h2 className="mt-1 truncate text-[20px] font-bold leading-tight tracking-[-0.02em]">
                {detail?.title ?? 'No conversation open'}
              </h2>
            </div>

            <div className="flex min-w-0 flex-wrap items-center gap-x-4 gap-y-2">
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
              {detail && (
                <>
                  <Button variant="ghost" size="sm" onClick={() => void exportChat('markdown')}>
                    Export MD
                  </Button>
                  <Button variant="ghost" size="sm" onClick={() => void exportChat('json')}>
                    Export JSON
                  </Button>
                </>
              )}
              <Button variant="outline" size="sm" onClick={() => setSettingsOpen(true)}>
                Settings
              </Button>
            </div>
          </div>
        </header>

        {problem && (
          <div
            role="alert"
            className="flex items-start justify-between gap-4 border-b border-accent bg-mist px-5 py-2.5 sm:px-8"
          >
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
          toolsBusy={streaming || toolBusy}
          onStart={startChat}
          onRegenerate={regenerateLast}
          onApproveTool={(call) => void decideTool(call, true)}
          onDenyTool={(call) => void decideTool(call, false)}
        />

        <Composer
          disabled={!detail}
          streaming={streaming}
          uploading={uploading}
          useDocuments={useDocuments}
          webSearch={webSearch}
          useTools={useTools}
          onUseDocumentsChange={setUseDocuments}
          onWebSearchChange={setWebSearch}
          onUseToolsChange={setUseTools}
          onSend={sendMessage}
          onStop={stopStreaming}
          onAttach={(file) => void uploadFile(file).catch(() => undefined)}
        />
      </main>

      <SettingsPanel
        open={settingsOpen}
        settings={settings}
        models={models}
        documents={documents}
        searchStatus={searchStatus}
        username={username}
        onClose={closeSettings}
        onSave={saveSettings}
        onThemePreview={applyTheme}
        onUpload={uploadFile}
        onDeleteDocument={deleteDocument}
        onIndexFolder={indexFolder}
        onChangePassword={api.account.changePassword}
        onLogout={() => void logout()}
      />
    </div>
  )
}
