import type { Theme } from '../api/types'

const STORAGE_KEY = 'locie.theme'
const DARK_QUERY = '(prefers-color-scheme: dark)'

export function storedTheme(): Theme {
  try {
    const value = localStorage.getItem(STORAGE_KEY)
    return value === 'LIGHT' || value === 'DARK' || value === 'SYSTEM' ? value : 'SYSTEM'
  } catch {
    return 'SYSTEM'
  }
}

/** Applies the theme to the document and remembers it for the next first paint. */
export function applyTheme(theme: Theme): void {
  const prefersDark = window.matchMedia(DARK_QUERY).matches
  const dark = theme === 'DARK' || (theme === 'SYSTEM' && prefersDark)
  document.documentElement.classList.toggle('dark', dark)
  try {
    localStorage.setItem(STORAGE_KEY, theme)
  } catch {
    // storage blocked: the theme still applies for this session
  }
  const meta = document.querySelector('meta[name="theme-color"]')
  if (meta) {
    meta.setAttribute('content', dark ? '#0b0b0c' : '#ffffff')
  }
}

/** Re-applies SYSTEM when the operating system switches look; returns the unsubscribe function. */
export function watchSystemTheme(): () => void {
  const query = window.matchMedia(DARK_QUERY)
  const listener = () => {
    if (storedTheme() === 'SYSTEM') {
      applyTheme('SYSTEM')
    }
  }
  query.addEventListener('change', listener)
  return () => query.removeEventListener('change', listener)
}
