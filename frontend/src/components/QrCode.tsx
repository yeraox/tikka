import QRCode from 'qrcode'
import { useEffect, useState } from 'react'

/** The ticket code as a QR, drawn in the browser (no external service). The text is always shown too. */
export function QrCode({ value, label }: { value: string; label: string }) {
  const [svg, setSvg] = useState<string | null>(null)
  useEffect(() => {
    let active = true
    QRCode.toString(value, { type: 'svg', margin: 2, errorCorrectionLevel: 'M', color: { dark: '#1A1215', light: '#FFFFFF' } })
      .then((markup) => active && setSvg(markup))
      .catch(() => active && setSvg(null))
    return () => {
      active = false
    }
  }, [value])
  // The markup comes from the qrcode library from our own code value, never from user HTML.
  return <div className="qr" role="img" aria-label={label} dangerouslySetInnerHTML={svg ? { __html: svg } : undefined} />
}
