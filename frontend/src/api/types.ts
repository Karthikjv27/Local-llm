export interface ModelView {
  name: string
  family: string | null
  parameterSize: string | null
  quantization: string | null
  sizeBytes: number
  modifiedAt: string | null
  running: boolean
  vramBytes: number | null
  expiresAt: string | null
}

export interface ChatSummary {
  id: string
  title: string
  model: string
  pinned: boolean
  archived: boolean
  createdAt: string
  updatedAt: string
}

export type MessageRole = 'USER' | 'ASSISTANT' | 'SYSTEM'

export interface MessageSource {
  path: string
  ordinal: number
  score: number
}

export interface MessageView {
  id: string
  role: MessageRole
  content: string
  model: string | null
  promptTokens: number | null
  completionTokens: number | null
  latencyMs: number | null
  tokensPerSec: number | null
  error: string | null
  cancelled: boolean
  sources: MessageSource[]
  createdAt: string
}

export type ToolCallStatus = 'PENDING' | 'APPROVED' | 'DENIED' | 'FAILED'

export interface ToolCall {
  id: string
  messageId: string | null
  commandId: string
  label: string
  args: string | null
  destructive: boolean
  status: ToolCallStatus
  commandRunId: string | null
  exitCode: number | null
  durationMs: number | null
  output: string | null
  error: string | null
  createdAt: string
  decidedAt: string | null
  continued: boolean
}

export interface ChatDetail {
  id: string
  title: string
  model: string
  systemPrompt: string | null
  pinned: boolean
  archived: boolean
  createdAt: string
  updatedAt: string
  messages: MessageView[]
  toolCalls: ToolCall[]
}

export type StreamEvent =
  | { type: 'token'; text: string }
  | { type: 'tool'; tool?: ToolCall }
  | { type: 'done'; message: MessageView }
  | { type: 'error'; error: string }

export interface AuthStatus {
  authenticated: boolean
  setupRequired: boolean
  username: string | null
}

export type Theme = 'SYSTEM' | 'LIGHT' | 'DARK'

export interface UserSettings {
  theme: Theme
  defaultModel: string | null
  systemPrompt: string | null
  documentsEnabled: boolean
  webSearchEnabled: boolean
  toolsEnabled: boolean
}

export interface SettingsPatch {
  theme?: Theme
  defaultModel?: string
  systemPrompt?: string
  documentsEnabled?: boolean
  webSearchEnabled?: boolean
  toolsEnabled?: boolean
}

export type DocumentSource = 'FOLDER' | 'UPLOAD'

export interface RagDocument {
  id: string
  path: string
  title: string
  sizeBytes: number
  chunks: number
  indexedAt: string
  source: DocumentSource
}

export interface RagIndexResult {
  added: number
  updated: number
  skipped: number
  removed: number
  chunks: number
  elapsedMs: number
  documents: RagDocument[]
}

export interface SearchStatus {
  provider: string
  available: boolean
}

export interface RetrievalOptions {
  useDocuments: boolean
  webSearch: boolean
  useTools: boolean
}
