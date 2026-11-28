// The light/dark preference. The colours themselves live in index.css; this only sets data-theme on <html>.
// index.html applies the saved value before first paint, so keep its storage key and colours in step with these.
import { useSyncExternalStore } from 'react'

export type Theme = 'light' | 'dark'

export const THEME_KEY = 'veyra-theme'
/** The browser chrome colour on phones: the page background of each theme. */
const CHROME: Record<Theme, string> = { light: '#F8F6F4', dark: '#17151B' }

const listeners = new Set<() => void>()

function current(): Theme {
  return document.documentElement.dataset.theme === 'dark' ? 'dark' : 'light'
}

function apply(theme: Theme) {
  document.documentElement.dataset.theme = theme
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', CHROME[theme])
  listeners.forEach((l) => l())
}

export function setTheme(theme: Theme) {
  apply(theme)
  try {
    localStorage.setItem(THEME_KEY, theme)
  } catch {
    // Storage can be blocked (private mode); the choice then lasts until the page is reloaded.
  }
}

// A change made in another tab applies here too. A removed or cleared value means the default, light.
window.addEventListener('storage', (e) => {
  if (e.key === THEME_KEY || e.key === null) apply(e.newValue === 'dark' ? 'dark' : 'light')
})

function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

export function useTheme(): Theme {
  return useSyncExternalStore(subscribe, current)
}
