import { useState } from 'react'
import type { FormEvent } from 'react'
import { api } from '../api/client'
import type { AuthStatus } from '../api/types'
import { Button } from '../ui/Button'
import { TextInput } from '../ui/TextInput'

interface AuthScreenProps {
  mode: 'setup' | 'login'
  onSuccess: (status: AuthStatus) => void
}

/** First-run account creation and the normal sign-in screen. */
export function AuthScreen({ mode, onSuccess }: AuthScreenProps) {
  const setup = mode === 'setup'
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (busy) {
      return
    }
    if (setup && password !== confirm) {
      setError('The two passwords do not match.')
      return
    }
    setBusy(true)
    setError(null)
    try {
      // Fetch first so the CSRF cookie exists before the first POST (for example after logout).
      await api.auth.me()
      const status = setup
        ? await api.auth.setup(username, password)
        : await api.auth.login(username, password)
      onSuccess(status)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not sign in')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="flex min-h-full items-center justify-center overflow-y-auto bg-paper px-5 py-12 text-ink">
      <div className="w-full max-w-sm">
        <div className="flex items-baseline justify-between border-b border-rule pb-3">
          <h1 className="text-[22px] font-bold leading-none tracking-[-0.03em]">LOCIE</h1>
          <span className="text-[10px] font-medium uppercase tracking-[0.18em] text-accent">Local</span>
        </div>
        <p className="mt-4 text-[10px] font-medium uppercase tracking-[0.18em] text-accent">
          {setup ? 'First run' : 'Sign in'}
        </p>
        <h2 className="mt-1 text-[26px] font-bold leading-tight tracking-[-0.02em]">
          {setup ? 'Create the local account.' : 'Welcome back.'}
        </h2>
        <p className="mt-3 text-[13px] leading-relaxed text-muted">
          {setup
            ? 'One account protects this machine\u2019s chats and documents. The password is stored only as a hash.'
            : 'Enter the username and password for this machine.'}
        </p>

        <form onSubmit={submit} className="mt-6 space-y-4">
          <div>
            <label htmlFor="auth-username" className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted">
              Username
            </label>
            <TextInput
              id="auth-username"
              className="mt-1"
              autoComplete="username"
              value={username}
              onChange={(event) => setUsername(event.target.value)}
              spellCheck={false}
              required
            />
          </div>
          <div>
            <label htmlFor="auth-password" className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted">
              Password
            </label>
            <TextInput
              id="auth-password"
              className="mt-1"
              type="password"
              autoComplete={setup ? 'new-password' : 'current-password'}
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              required
            />
            {setup && (
              <p className="mt-1 font-mono text-[10px] uppercase tracking-[0.08em] text-muted">
                8 to 128 characters
              </p>
            )}
          </div>
          {setup && (
            <div>
              <label htmlFor="auth-confirm" className="text-[10px] font-medium uppercase tracking-[0.18em] text-muted">
                Confirm password
              </label>
              <TextInput
                id="auth-confirm"
                className="mt-1"
                type="password"
                autoComplete="new-password"
                value={confirm}
                onChange={(event) => setConfirm(event.target.value)}
                required
              />
            </div>
          )}

          {error && (
            <p role="alert" className="border-l-2 border-accent pl-3 text-[12px] leading-relaxed text-accent">
              {error}
            </p>
          )}

          <Button type="submit" className="w-full" disabled={busy}>
            {busy ? 'Working…' : setup ? 'Create account and sign in' : 'Sign in'}
          </Button>
        </form>

        {!setup && (
          <p className="mt-6 border-t border-rule pt-3 text-[11px] leading-relaxed text-muted">
            Forgot the password? On this computer, open the Locie folder and run{' '}
            <span className="font-mono text-ink">reset-password.cmd</span> (Windows) or{' '}
            <span className="font-mono text-ink">reset-password.sh</span> (Linux, macOS). It sets a new
            password for this account.
          </p>
        )}
      </div>
    </div>
  )
}
