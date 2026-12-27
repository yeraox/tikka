export type SeatLook = 'free' | 'taken' | 'selected' | 'accessible' | 'companion' | 'recommended' | 'dimmed'

/** The front-view seat: backrest, two short armrests and a cushion. State is told by fill and marks, not colour alone. */
export function SeatGlyph({ look, size = 28 }: { look: SeatLook; size?: number }) {
  return (
    <svg className={`seat-glyph seat-glyph--${look}`} width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <path className="seat-glyph__shape" d="M7.2 13V6.3A2.8 2.8 0 0 1 10 3.5h4a2.8 2.8 0 0 1 2.8 2.8V13" />
      <rect className="seat-glyph__shape" x="3.5" y="10" width="3.4" height="8" rx="1.5" />
      <rect className="seat-glyph__shape" x="17.1" y="10" width="3.4" height="8" rx="1.5" />
      <path className="seat-glyph__shape" d="M6.9 13.2h10.2v4.6H6.9zM8.5 18v2.5M15.5 18v2.5" />
      {look === 'selected' && <circle className="seat-glyph__plate" cx="12" cy="8.6" r="2.6" />}
      {look === 'accessible' && (
        <g className="seat-glyph__mark" transform="translate(7.4 4.4) scale(.4)">
          <circle cx="11" cy="4.3" r="1.6" />
          <path d="M11 7.5v6.2h5.5l2.4 5M11 10.6h5M8.4 11.8a5 5 0 1 0 6.9 6.8" />
        </g>
      )}
      {look === 'recommended' && <path className="seat-glyph__mark" d="M12 4.6l1.2 2.5 2.7.3-2 1.9.5 2.7-2.4-1.3-2.4 1.3.5-2.7-2-1.9 2.7-.3z" />}
      {look === 'companion' && <path className="seat-glyph__mark" d="M12 6.2v5M9.5 8.7h5" />}
    </svg>
  )
}
