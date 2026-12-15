import type {
  AuthStatus,
  ChatDetail,
  ChatSummary,
  ModelView,
  RagDocument,
  RagIndexResult,
  RetrievalOptions,
  SearchStatus,
  SettingsPatch,
  StreamEvent,
  ToolCall,
  UserSettings,
} from './types'

const jsonHeaders = { 'Content-Type': 'application/json' }

/** Reads the CSRF cookie Spring writes; the SPA sends it back on every change request. */
function csrfToken(): string | null {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/)
  return match ? decodeURIComponent(match[1]) : null
}

function writeHeaders(json: boolean): Record<string, string> {
  const headers: Record<string, string> = {}
  if (json) {
    headers['Content-Type'] = jsonHeaders['Content-Type']
  }
  const token = csrfToken()
  if (token) {
    headers['X-XSRF-TOKEN'] = token
  }
  return headers
}

async function problemOf(response: Response): Promise<Error> {
  const problem = await response.json().catch(() => null)
  return new Error(problem?.detail ?? `Request failed (${response.status})`)
}

async function readJson<T>(response: Response): Promise<T> {
  if (!response.ok) {
    throw await problemOf(response)
  }
  return response.json() as Promise<T>
}

async function sendJson<T>(url: string, method: string, body?: unknown): Promise<T> {
  const response = await fetch(url, {
    method,
    headers: writeHeaders(body !== undefined),
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  return readJson<T>(response)
}

async function sendEmpty(url: string, method: string): Promise<void> {
  const response = await fetch(url, { method, headers: writeHeaders(false) })
  if (!response.ok) {
    throw await problemOf(response)
  }
}

/** Sends a JSON body and expects no body back (204). */
async function sendJsonNoContent(url: string, method: string, body: unknown): Promise<void> {
  const response = await fetch(url, {
    method,
    headers: writeHeaders(true),
    body: JSON.stringify(body),
  })
  if (!response.ok) {
    throw await problemOf(response)
  }
}

function filenameFrom(response: Response, fallback: string): string {
  const disposition = response.headers.get('Content-Disposition') ?? ''
  const extended = disposition.match(/filename\*=UTF-8''([^;]+)/i)
  if (extended) {
    return decodeURIComponent(extended[1])
  }
  const plain = disposition.match(/filename="?([^";]+)"?/i)
  return plain ? plain[1] : fallback
}

/**
 * The interface talks to resource groups only: auth, settings, models, chats, documents, search
 * and tool calls. Adding a feature means adding one group here, not a new transport.
 */
export const api = {
  auth: {
    me: () => fetch('/api/auth/me').then(readJson<AuthStatus>),
    setup: (username: string, password: string) =>
      sendJson<AuthStatus>('/api/auth/setup', 'POST', { username, password }),
    login: (username: string, password: string) =>
      sendJson<AuthStatus>('/api/auth/login', 'POST', { username, password }),
    logout: () => sendEmpty('/api/auth/logout', 'POST'),
  },

  account: {
    changePassword: (currentPassword: string, newPassword: string) =>
      sendJsonNoContent('/api/account/password', 'PUT', { currentPassword, newPassword }),
  },

  settings: {
    get: () => fetch('/api/settings').then(readJson<UserSettings>),
    update: (patch: SettingsPatch) => sendJson<UserSettings>('/api/settings', 'PUT', patch),
  },

  models: () => fetch('/api/models').then(readJson<ModelView[]>),

  chats: (query = '') => {
    const suffix = query ? `?q=${encodeURIComponent(query)}` : ''
    return fetch(`/api/chats${suffix}`).then(readJson<ChatSummary[]>)
  },

  chat: (id: string) => fetch(`/api/chats/${id}`).then(readJson<ChatDetail>),

  createChat: (model: string, systemPrompt?: string) =>
    sendJson<ChatDetail>('/api/chats', 'POST', { model, systemPrompt }),

  updateChat: (id: string, patch: { model?: string; title?: string }) =>
    fetch(`/api/chats/${id}`, {
      method: 'PATCH',
      headers: writeHeaders(true),
      body: JSON.stringify(patch),
    }).then(readJson<ChatDetail>),

  deleteChat: (id: string) => sendEmpty(`/api/chats/${id}`, 'DELETE'),

  /** Server-side stop, so the reply ends even if this browser stops listening. */
  stopChat: (id: string) => sendJson<{ stopped: boolean }>(`/api/chats/${id}/stop`, 'POST'),

  /** Downloads one conversation as Markdown or JSON, using the signed-in session. */
  exportChat: async (id: string, format: 'markdown' | 'json'): Promise<string> => {
    const response = await fetch(`/api/chats/${id}/export?format=${format}`)
    if (!response.ok) {
      throw await problemOf(response)
    }
    const blob = await response.blob()
    const filename = filenameFrom(response, `chat.${format === 'json' ? 'json' : 'md'}`)
    const url = URL.createObjectURL(blob)
    const anchor = document.createElement('a')
    anchor.href = url
    anchor.download = filename
    document.body.appendChild(anchor)
    anchor.click()
    anchor.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    return filename
  },

  documents: () => fetch('/api/rag/documents').then(readJson<RagDocument[]>),

  uploadDocument: async (file: File): Promise<RagDocument> => {
    const form = new FormData()
    form.append('file', file)
    const response = await fetch('/api/rag/upload', {
      method: 'POST',
      headers: writeHeaders(false),
      body: form,
    })
    return readJson<RagDocument>(response)
  },

  deleteDocument: (id: string) => sendEmpty(`/api/rag/documents/${id}`, 'DELETE'),

  indexFolder: (path: string) => sendJson<RagIndexResult>('/api/rag/index', 'POST', { path }),

  searchStatus: () => fetch('/api/search/status').then(readJson<SearchStatus>),

  approveToolCall: (chatId: string, callId: string) =>
    sendJson<ToolCall>(`/api/chats/${chatId}/tool-calls/${callId}/approve`, 'POST'),

  denyToolCall: (chatId: string, callId: string) =>
    sendJson<ToolCall>(`/api/chats/${chatId}/tool-calls/${callId}/deny`, 'POST'),
}

/**
 * Reads an SSE response body and hands every frame to `onEvent`. `EventSource` cannot POST, so the
 * body is read from fetch and split on blank lines.
 */
async function consume<T>(response: Response, onEvent: (event: T) => void): Promise<void> {
  if (!response.ok || !response.body) {
    throw await problemOf(response)
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''

  while (true) {
    const { done, value } = await reader.read()
    if (done) {
      break
    }
    buffer += decoder.decode(value, { stream: true })

    let boundary = buffer.indexOf('\n\n')
    while (boundary >= 0) {
      const frame = buffer.slice(0, boundary)
      buffer = buffer.slice(boundary + 2)

      const payload = frame
        .split('\n')
        .filter((line) => line.startsWith('data:'))
        .map((line) => line.slice(5).trim())
        .join('\n')

      if (payload) {
        try {
          onEvent(JSON.parse(payload) as T)
        } catch {
          // ignore an unparsable frame rather than killing the stream
        }
      }
      boundary = buffer.indexOf('\n\n')
    }
  }
}

function streamHeaders(): Record<string, string> {
  return { ...writeHeaders(true), Accept: 'text/event-stream' }
}

export async function streamMessage(
  chatId: string,
  content: string,
  options: RetrievalOptions,
  onEvent: (event: StreamEvent) => void,
  signal: AbortSignal,
): Promise<void> {
  const response = await fetch(`/api/chats/${chatId}/messages`, {
    method: 'POST',
    headers: streamHeaders(),
    body: JSON.stringify({
      content,
      useDocuments: options.useDocuments,
      webSearch: options.webSearch,
      useTools: options.useTools,
    }),
    signal,
  })
  await consume(response, onEvent)
}

export async function regenerateReply(
  chatId: string,
  options: RetrievalOptions,
  onEvent: (event: StreamEvent) => void,
  signal: AbortSignal,
): Promise<void> {
  const query = `documents=${options.useDocuments}&web=${options.webSearch}&tools=${options.useTools}`
  const response = await fetch(`/api/chats/${chatId}/regenerate?${query}`, {
    method: 'POST',
    headers: streamHeaders(),
    signal,
  })
  await consume(response, onEvent)
}

export async function continueAfterTool(
  chatId: string,
  callId: string,
  onEvent: (event: StreamEvent) => void,
  signal: AbortSignal,
): Promise<void> {
  const response = await fetch(`/api/chats/${chatId}/tool-calls/${callId}/continue`, {
    method: 'POST',
    headers: streamHeaders(),
    signal,
  })
  await consume(response, onEvent)
}
