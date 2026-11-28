import { MoonIcon, SunHomeIcon } from './icons'
import { setTheme, useTheme } from './themeStore'

/** Switches between the light and dark theme. The icon and name describe the theme you would switch to. */
export default function ThemeToggle({ className = '' }: { className?: string }) {
  const dark = useTheme() === 'dark'
  const label = dark ? 'Switch to light theme' : 'Switch to dark theme'
  const Icon = dark ? SunHomeIcon : MoonIcon
  return (
    <button type="button" onClick={() => setTheme(dark ? 'light' : 'dark')} aria-label={label} title={label}
      className={`btn-secondary grid h-9 w-9 shrink-0 place-items-center rounded-lg ${className}`}>
      <Icon width={18} height={18} />
    </button>
  )
}
