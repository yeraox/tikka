const PATHS = {
  back: <path d="M19 12H5M11 6l-6 6 6 6" />,
  chevron: <path d="M9 6l6 6-6 6" />,
  chevronDown: <path d="M6 9l6 6 6-6" />,
  check: <path d="M5 12.5l4.5 4.5L19 7" />,
  warning: <><path d="M12 4l9.2 16H2.8z" /><path d="M12 10v4.2M12 17.3v.1" /></>,
  info: <><circle cx="12" cy="12" r="9" /><path d="M12 11v5.5M12 7.8v.1" /></>,
  alert: <><circle cx="12" cy="12" r="9" /><path d="M12 7.5v5.5M12 16.2v.1" /></>,
  clock: <><circle cx="12" cy="12" r="9" /><path d="M12 7v5l3.2 2" /></>,
  search: <><circle cx="11" cy="11" r="6.5" /><path d="M16 16l4.5 4.5" /></>,
  close: <path d="M6 6l12 12M18 6L6 18" />,
  lock: <><rect x="5" y="11" width="14" height="9.5" rx="2" /><path d="M8 11V8a4 4 0 0 1 8 0v3" /></>,
  card: <><rect x="3" y="6" width="18" height="12.5" rx="2" /><path d="M3 10.2h18M7 15h4" /></>,
  offline: <path d="M3 3l18 18M8.6 16.4a5 5 0 0 1 6.3-.4M5.2 12.8a10 10 0 0 1 4.4-2.4M18.9 12.9a10 10 0 0 0-3-2M2 9a15 15 0 0 1 4.6-2.9M22 9a15 15 0 0 0-11.5-3.9M12 19.6v.1" />,
  refresh: <><path d="M20 12a8 8 0 1 1-2.4-5.7L20 8.7" /><path d="M20 3.8v4.9h-4.9" /></>,
  globe: <><circle cx="12" cy="12" r="9" /><path d="M3 12h18M12 3c2.6 2.8 3.8 5.8 3.8 9s-1.2 6.2-3.8 9c-2.6-2.8-3.8-5.8-3.8-9S9.4 5.8 12 3z" /></>,
  sun: <><circle cx="12" cy="12" r="4" /><path d="M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4" /></>,
  logout: <path d="M10 4H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h4M15 8l4 4-4 4M19 12H9" />,
  ticket: <><path d="M4 7a1 1 0 0 1 1-1h14a1 1 0 0 1 1 1v3a2 2 0 0 0 0 4v3a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-3a2 2 0 0 0 0-4z" /><path d="M14.5 6.5v2M14.5 11v2M14.5 15.5v2" /></>,
  hourglass: <path d="M7 3.5h10M7 20.5h10M8 3.5c0 4.5 8 4.5 8 8.5s-8 4-8 8.5M16 3.5c0 4.5-8 4.5-8 8.5s8 4 8 8.5" />,
  wheelchair: <><circle cx="11" cy="4.3" r="1.6" /><path d="M11 7.5v6.2h5.5l2.4 5M11 10.6h5M8.4 11.8a5 5 0 1 0 6.9 6.8" /></>,
  plus: <path d="M12 5v14M5 12h14" />,
  minus: <path d="M5 12h14" />,
  user: <><circle cx="12" cy="8" r="4" /><path d="M4.5 20c1.4-3.6 4.4-5.3 7.5-5.3s6.1 1.7 7.5 5.3" /></>,
  users: <><circle cx="9" cy="8.5" r="3.5" /><path d="M2.5 19.5c1.1-3.2 3.6-4.7 6.5-4.7s5.4 1.5 6.5 4.7M15.5 5.3a3.5 3.5 0 0 1 0 6.4M18 14.9c1.6.6 2.8 2 3.5 4.6" /></>,
  grid: <><rect x="4" y="4" width="7" height="7" rx="1.5" /><rect x="13" y="4" width="7" height="7" rx="1.5" /><rect x="4" y="13" width="7" height="7" rx="1.5" /><rect x="13" y="13" width="7" height="7" rx="1.5" /></>,
  review: <><path d="M8 3.5h8v3H8z" /><path d="M16 5h2a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1h2" /><path d="M8.5 13l2.5 2.5 4.5-5" /></>,
  send: <path d="M21 3L10 14M21 3l-7 18-4-7-7-4z" />,
  ban: <><circle cx="12" cy="12" r="9" /><path d="M5.6 5.6l12.8 12.8" /></>,
  ok: <><circle cx="12" cy="12" r="9" /><path d="M8 12.3l2.8 2.8L16.2 9.5" /></>,
  cross: <><circle cx="12" cy="12" r="9" /><path d="M9 9l6 6M15 9l-6 6" /></>,
  draft: <><path d="M6 3.5h8l4 4v13H6z" /><path d="M14 3.5v4h4M9 13h6M9 16.5h4" /></>,
  sliders: <><path d="M4 7h9M17 7h3M4 17h3M11 17h9" /><circle cx="15" cy="7" r="2" /><circle cx="9" cy="17" r="2" /></>,
  star: <path d="M12 3.5l2.6 5.5 5.9.7-4.4 4 1.2 5.9L12 16.7l-5.3 2.9 1.2-5.9-4.4-4 5.9-.7z" fill="currentColor" />,
  menu: <path d="M4 7h16M4 12h16M4 17h16" />,
  pin: <><path d="M12 21s-6.5-5.6-6.5-11a6.5 6.5 0 0 1 13 0c0 5.4-6.5 11-6.5 11z" /><circle cx="12" cy="10" r="2.4" /></>,
  pulse: <path d="M3 12.5h4l2.5-7 5 13 2.5-6H21" />,
  home: <path d="M4 11.2L12 4.5l8 6.7V20h-5.5v-5.5h-5V20H4z" />,
  calendar: <><rect x="4" y="5.5" width="16" height="14.5" rx="2" /><path d="M4 10h16M8.5 3.5v4M15.5 3.5v4M8 14h.1M12 14h.1M16 14h.1" /></>,
  print: <><path d="M7 8.5V3.5h10v5M7 17H4.5V10a1.5 1.5 0 0 1 1.5-1.5h12a1.5 1.5 0 0 1 1.5 1.5v7H17" /><path d="M7 14h10v6.5H7z" /></>,
  seat: <><path d="M7.2 13V6.3A2.8 2.8 0 0 1 10 3.5h4a2.8 2.8 0 0 1 2.8 2.8V13" /><rect x="3.5" y="10" width="3.4" height="8" rx="1.5" /><rect x="17.1" y="10" width="3.4" height="8" rx="1.5" /><path d="M6.9 13.2h10.2v4.6H6.9zM8.5 18v2.5M15.5 18v2.5" /></>,
}

export type IconName = keyof typeof PATHS

/** Decorative by default; pass `label` when the icon carries meaning on its own. */
export function Icon({ name, size = 20, label, className }: { name: IconName; size?: number; label?: string; className?: string }) {
  return (
    <svg
      className={`icon ${className ?? ''}`}
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.8}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden={label ? undefined : true}
      role={label ? 'img' : undefined}
      aria-label={label}
      focusable="false"
    >
      {PATHS[name]}
    </svg>
  )
}
