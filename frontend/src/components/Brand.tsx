/** The wordmark: a plain "i" whose dot is the brass number plate. */
export function Wordmark({ className }: { className?: string }) {
  return (
    <span className={`wordmark ${className ?? ''}`} aria-hidden="true">
      t<span className="wordmark__i">ı<span className="wordmark__dot" /></span>kka
    </span>
  )
}
