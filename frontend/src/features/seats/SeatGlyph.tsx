export type SeatLook = 'free' | 'taken' | 'selected' | 'accessible' | 'companion' | 'recommended' | 'dimmed'

/**
 * A seat from above, looking up to the stage: the cushion ahead and the back behind, with an armrest at each side. The map
 * turns it with its row; its marks stay upright. State is told by fill and marks, not colour alone.
 */
export function SeatGlyph({ look, size = 28 }: { look: SeatLook; size?: number }) {
  return (
    <svg className={`seat-glyph seat-glyph--${look}`} width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <rect data-part="cushion" className="seat-glyph__shape" x="6" y="2.6" width="12" height="13" rx="3" />
      <rect className="seat-glyph__shape" x="2.4" y="7" width="3.4" height="11" rx="1.7" />
      <rect className="seat-glyph__shape" x="18.2" y="7" width="3.4" height="11" rx="1.7" />
      <rect data-part="back" className="seat-glyph__shape seat-glyph__back" x="4" y="17" width="16" height="4.4" rx="2.2" />
      {look === 'selected' && <circle className="seat-glyph__plate" cx="12" cy="9.1" r="3" />}
      {look === 'accessible' && (
        <g className="seat-glyph__upright">
          <g className="seat-glyph__mark" transform="translate(7.2 3.8) scale(.42)">
            <circle cx="11" cy="4.3" r="1.6" />
            <path d="M11 7.5v6.2h5.5l2.4 5M11 10.6h5M8.4 11.8a5 5 0 1 0 6.9 6.8" />
          </g>
        </g>
      )}
      {look === 'recommended' && (
        <g className="seat-glyph__upright"><path className="seat-glyph__mark" d="M12 5.2l1.2 2.5 2.7.3-2 1.9.5 2.7-2.4-1.3-2.4 1.3.5-2.7-2-1.9 2.7-.3z" /></g>
      )}
      {look === 'companion' && <path className="seat-glyph__mark" d="M12 6.6v5M9.5 9.1h5" />}
    </svg>
  )
}
