import { useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import type { ModelView, RagDocument, RagIndexResult, SearchStatus, SettingsPatch, Theme, UserSettings } from '../api/types'
import { gigabytes } from '../lib/format'
import { Button } from '../ui/Button'
import { TextInput } from '../ui/TextInput'

interface SettingsPanelProps {
  open: boolean
  settings: UserSettings | null
  models: ModelView[]
  documents: RagDocument[]
  searchStatus: SearchStatus | null
  username: string | null
  onClose: () => void
  onSave: (patch: SettingsPatch) => Promise<void>
  onThemePreview: (theme: Theme) => void
  onUpload: (file: File) => Promise<RagDocument>
  onDeleteDocument: (id: string) => Promise<void>
  onIndexFolder: (path: string) => Promise<RagIndexResult>
  onChangePassword: (currentPassword: string, newPassword: string) => Promise<void>
  onLogout: () => void
}

const THEMES: Theme[] = ['SYSTEM', 'LIGHT', 'DARK']
const THEME_LABEL: Record<Theme, string> = { SYSTEM: 'System', LIGHT: 'Light', DARK: 'Dark' }

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="border-t border-rule px-6 py-5">
      <h3 className="text-[10px] font-medium uppercase tracking-[0.18em] text-accent">{title}</h3>
      <div className="mt-3 space-y-3">{children}</div>
    </section>
  )
}

function Check({
  checked,
  onChange,
  label,
  hint,
}: {
  checked: boolean
  onChange: (value: boolean) => void
  label: string
  hint: string
}) {
  return (
    <label className="flex items-start gap-3 text-[13px]">
      <input
        type="checkbox"
        checked={checked}
        onChange={(event) => onChange(event.target.checked)}
        className="mt-0.5 h-4 w-4 accent-[var(--tone-accent)]"
      />
      <span>
        <span className="block text-ink">{label}</span>
        <span className="block text-[11px] leading-relaxed text-muted">{hint}</span>
      </span>
    </label>
  )
}

/** Right-side panel: appearance, defaults, feature switches, documents and account. */
export function SettingsPanel({
  open,
  settings,
  models,
  documents,
  searchStatus,
  username,
  onClose,
  onSave,
  onThemePreview,
  onUpload,
  onDeleteDocument,
  onIndexFolder,
  onChangePassword,
  onLogout,
}: SettingsPanelProps) {
  const [theme, setTheme] = useState<Theme>('SYSTEM')
  const [defaultModel, setDefaultModel] = useState('')
  const [systemPrompt, setSystemPrompt] = useState('')
  const [documentsEnabled, setDocumentsEnabled] = useState(true)
  const [webSearchEnabled, setWebSearchEnabled] = useState(false)
  const [toolsEnabled, setToolsEnabled] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [uploading, setUploading] = useState(false)
  const [folder, setFolder] = useState('')
  const [indexing, setIndexing] = useState(false)
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [changingPassword, setChangingPassword] = useState(false)
  const fileInput = useRef<HTMLInputElement>(null)
  const wasOpen = useRef(false)

  // Copy the saved settings into the form only when the panel opens, so a save that refreshes
  // the settings prop does not wipe the "Settings saved" note or the fields being edited.
  useEffect(() => {
    if (open && !wasOpen.current && settings) {
      setTheme(settings.theme)
      setDefaultModel(settings.defaultModel ?? '')
      setSystemPrompt(settings.systemPrompt ?? '')
      setDocumentsEnabled(settings.documentsEnabled)
      setWebSearchEnabled(settings.webSearchEnabled)
      setToolsEnabled(settings.toolsEnabled)
      setCurrentPassword('')
      setNewPassword('')
      setConfirmPassword('')
      setError(null)
      setNotice(null)
    }
    wasOpen.current = open
  }, [settings, open])

  if (!open || !settings) {
    return null
  }

  const chooseTheme = (next: Theme) => {
    setTheme(next)
    onThemePreview(next)
  }

  const save = async () => {
    setBusy(true)
    setError(null)
    setNotice(null)
    try {
      await onSave({
        theme,
        defaultModel,
        systemPrompt,
        documentsEnabled,
        webSearchEnabled,
        toolsEnabled,
      })
      setNotice('Settings saved.')
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not save settings')
    } finally {
      setBusy(false)
    }
  }

  const upload = async (file: File) => {
    setUploading(true)
    setError(null)
    setNotice(null)
    try {
      const document = await onUpload(file)
      setNotice(`Indexed ${document.title} (${document.chunks} chunks).`)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not upload the file')
    } finally {
      setUploading(false)
    }
  }

  const remove = async (document: RagDocument) => {
    setError(null)
    setNotice(null)
    try {
      await onDeleteDocument(document.id)
      setNotice(`Removed ${document.title}.`)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not remove the document')
    }
  }

  const changePassword = async () => {
    setChangingPassword(true)
    setError(null)
    setNotice(null)
    try {
      await onChangePassword(currentPassword, newPassword)
      setCurrentPassword('')
      setNewPassword('')
      setConfirmPassword('')
      setNotice('Password changed.')
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not change the password')
    } finally {
      setChangingPassword(false)
    }
  }

  const indexFolder = async () => {
    if (!folder.trim()) {
      return
    }
    setIndexing(true)
    setError(null)
    setNotice(null)
    try {
      const result = await onIndexFolder(folder.trim())
      setNotice(
        `Folder indexed: ${result.added} added, ${result.updated} updated, ${result.skipped} skipped, ${result.removed} removed.`,
      )
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not index the folder')
    } finally {
      setIndexing(false)
    }
  }

  return (
    <div
      className="fixed inset-0 z-40 flex justify-end bg-ink/30"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) {
          onClose()
        }
      }}
    >
      <section
        role="dialog"
        aria-modal="true"
        aria-label="Settings"
        className="flex h-full w-full max-w-md flex-col border-l border-rule bg-paper text-ink"
      >
        <header className="flex items-baseline justify-between px-6 pb-4 pt-6">
          <div>
            <p className="text-[10px] font-medium uppercase tracking-[0.18em] text-accent">Locie</p>
            <h2 className="mt-1 text-[20px] font-bold leading-tight tracking-[-0.02em]">Settings</h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close settings"
            className="text-[13px] text-muted transition-colors hover:text-ink"
          >
            ✕
          </button>
        </header>

        <div className="min-h-0 flex-1 overflow-y-auto">
          <Section title="Appearance">
            <div className="flex gap-2" role="group" aria-label="Theme">
              {THEMES.map((option) => (
                <Button
                  key={option}
                  size="sm"
                  variant={theme === option ? 'solid' : 'outline'}
                  aria-pressed={theme === option}
                  onClick={() => chooseTheme(option)}
                >
                  {THEME_LABEL[option]}
                </Button>
              ))}
            </div>
            <p className="text-[11px] leading-relaxed text-muted">
              System follows the operating system. Saved with the other settings below.
            </p>
          </Section>

          <Section title="Defaults for new chats">
            <div>
              <label htmlFor="settings-model" className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted">
                Default model
              </label>
              <select
                id="settings-model"
                value={defaultModel}
                onChange={(event) => setDefaultModel(event.target.value)}
                className="mt-1 w-full border border-rule bg-paper px-3 py-2 text-[13px] text-ink focus:border-accent focus:outline-none"
              >
                <option value="">Pick automatically</option>
                {models.map((model) => (
                  <option key={model.name} value={model.name}>
                    {model.name} · {gigabytes(model.sizeBytes)}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label htmlFor="settings-prompt" className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted">
                System prompt
              </label>
              <textarea
                id="settings-prompt"
                value={systemPrompt}
                onChange={(event) => setSystemPrompt(event.target.value)}
                rows={3}
                placeholder="Optional instructions for every new chat"
                className="mt-1 w-full resize-y border border-rule bg-paper px-3 py-2 text-[13px] leading-relaxed text-ink placeholder:text-muted/70 focus:border-accent focus:outline-none"
              />
            </div>
          </Section>

          <Section title="Features">
            <Check
              checked={documentsEnabled}
              onChange={setDocumentsEnabled}
              label="Use my documents"
              hint="Add matching passages from indexed files to each prompt."
            />
            <Check
              checked={webSearchEnabled}
              onChange={setWebSearchEnabled}
              label="Use web search"
              hint={
                searchStatus?.available
                  ? `Search the web with ${searchStatus.provider} when a prompt is sent.`
                  : 'No search provider is ready. Set one up on the server first.'
              }
            />
            <Check
              checked={toolsEnabled}
              onChange={setToolsEnabled}
              label="Offer tools"
              hint="Let models that support tools propose allowlisted commands. Each command waits for approval."
            />
          </Section>

          <Section title="Documents">
            <div className="flex flex-wrap items-center gap-2">
              <Button size="sm" onClick={() => fileInput.current?.click()} disabled={uploading}>
                {uploading ? 'Uploading…' : 'Upload file'}
              </Button>
              <span className="text-[11px] text-muted">Text, code, Markdown, CSV, JSON, PDF or DOCX</span>
              <input
                ref={fileInput}
                type="file"
                accept=".txt,.md,.markdown,.csv,.json,.xml,.yaml,.yml,.html,.css,.js,.ts,.tsx,.py,.java,.sql,.log,.pdf,.docx"
                className="hidden"
                onChange={(event) => {
                  const file = event.target.files?.[0]
                  if (file) {
                    void upload(file)
                  }
                  event.target.value = ''
                }}
              />
            </div>

            <div className="flex gap-2">
              <TextInput
                value={folder}
                onChange={(event) => setFolder(event.target.value)}
                placeholder="Folder path to index, e.g. D:/notes"
                spellCheck={false}
              />
              <Button size="sm" variant="outline" onClick={() => void indexFolder()} disabled={indexing || !folder.trim()}>
                {indexing ? 'Indexing…' : 'Index'}
              </Button>
            </div>

            {documents.length === 0 ? (
              <p className="text-[12px] text-muted">No documents indexed yet.</p>
            ) : (
              <ul className="border-t border-rule">
                {documents.map((document) => (
                  <li key={document.id} className="flex items-start gap-3 border-b border-rule py-2.5">
                    <div className="min-w-0 flex-1">
                      <p className="truncate text-[13px] font-medium">{document.title}</p>
                      <p className="mt-0.5 font-mono text-[10px] uppercase tracking-[0.06em] text-muted">
                        {document.source === 'UPLOAD' ? 'Upload' : 'Folder'} · {document.chunks} chunks ·{' '}
                        {Math.max(1, Math.round(document.sizeBytes / 1024))} KB
                      </p>
                    </div>
                    <button
                      type="button"
                      onClick={() => void remove(document)}
                      aria-label={`Delete ${document.title}`}
                      title="Delete document"
                      className="shrink-0 text-[13px] text-muted transition-colors hover:text-accent"
                    >
                      ✕
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </Section>

          <Section title="Account">
            <p className="text-[13px]">
              Signed in as <span className="font-medium">{username ?? 'local user'}</span>
            </p>
            <Button size="sm" variant="outline" onClick={onLogout}>
              Log out
            </Button>

            <form
              className="space-y-3 border-t border-rule pt-3"
              onSubmit={(event) => {
                event.preventDefault()
                if (newPassword !== confirmPassword) {
                  setError('The two new passwords do not match.')
                  setNotice(null)
                  return
                }
                void changePassword()
              }}
            >
              <h4 className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted">Change password</h4>
              <div>
                <label
                  htmlFor="settings-current-password"
                  className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted"
                >
                  Current password
                </label>
                <TextInput
                  id="settings-current-password"
                  className="mt-1"
                  type="password"
                  autoComplete="current-password"
                  value={currentPassword}
                  onChange={(event) => setCurrentPassword(event.target.value)}
                  required
                />
              </div>
              <div>
                <label
                  htmlFor="settings-new-password"
                  className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted"
                >
                  New password
                </label>
                <TextInput
                  id="settings-new-password"
                  className="mt-1"
                  type="password"
                  autoComplete="new-password"
                  value={newPassword}
                  onChange={(event) => setNewPassword(event.target.value)}
                  required
                />
                <p className="mt-1 font-mono text-[10px] uppercase tracking-[0.08em] text-muted">8 to 128 characters</p>
              </div>
              <div>
                <label
                  htmlFor="settings-confirm-password"
                  className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted"
                >
                  Confirm new password
                </label>
                <TextInput
                  id="settings-confirm-password"
                  className="mt-1"
                  type="password"
                  autoComplete="new-password"
                  value={confirmPassword}
                  onChange={(event) => setConfirmPassword(event.target.value)}
                  required
                />
              </div>
              <Button
                type="submit"
                size="sm"
                variant="outline"
                disabled={changingPassword || !currentPassword || !newPassword || !confirmPassword}
              >
                {changingPassword ? 'Changing…' : 'Change password'}
              </Button>
            </form>
          </Section>
        </div>

        <footer className="border-t border-rule px-6 py-4">
          {error && (
            <p role="alert" className="mb-2 border-l-2 border-accent pl-3 text-[12px] text-accent">
              {error}
            </p>
          )}
          {notice && <p className="mb-2 text-[12px] text-muted">{notice}</p>}
          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={onClose}>
              Close
            </Button>
            <Button onClick={() => void save()} disabled={busy}>
              {busy ? 'Saving…' : 'Save settings'}
            </Button>
          </div>
        </footer>
      </section>
    </div>
  )
}
