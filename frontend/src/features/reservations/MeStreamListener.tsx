import { useEffect } from 'react'
import { useAuth } from '../../app/AuthProvider'
import { useI18n } from '../../app/I18nProvider'
import { useNotices } from '../../app/NoticesProvider'

/** Listens to /api/me/stream while signed in and turns its messages into personal notices. */
export function MeStreamListener() {
  const { account } = useAuth()
  const isBuyer = account?.role === 'BUYER'
  const { t } = useI18n()
  const { notify } = useNotices()

  useEffect(() => {
    if (!isBuyer || typeof EventSource === 'undefined') return
    const source = new EventSource('/api/me/stream', { withCredentials: true })
    source.addEventListener('reservation-expired', (message) => {
      const { eventId } = JSON.parse((message as MessageEvent<string>).data) as { eventId: number }
      notify({
        tone: 'warning',
        title: t('notice.expired'),
        text: t('notice.expiredText'),
        action: { label: t('notice.chooseOther'), to: `/eventos/${eventId}/plazas` },
      })
    })
    source.addEventListener('order', (message) => {
      const { status: orderStatus } = JSON.parse((message as MessageEvent<string>).data) as { status: string }
      if (orderStatus === 'PAID') notify({ tone: 'success', title: t('notice.paid') })
      else if (orderStatus === 'FAILED') notify({ tone: 'warning', title: t('notice.failed') })
    })
    return () => source.close()
  }, [isBuyer, t, notify])

  return null
}
