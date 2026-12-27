import { useEffect } from 'react'
import { Navigate, useParams } from 'react-router'
import { orders } from '../api/endpoints'
import { useI18n } from '../app/I18nProvider'
import { ButtonLink } from '../components/Button'
import { Icon } from '../components/Icon'
import { ErrorState, Loading } from '../components/StateMessage'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useQuery } from '../hooks/useQuery'

const POLL_MS = 1000

export default function OrderPage() {
  const { orderId = '' } = useParams()
  const { t, price, error: errorText } = useI18n()
  const query = useQuery((signal) => orders.one(orderId, signal), [orderId])
  const order = query.data
  const pending = order?.status === 'PENDING'
  useDocumentTitle(pending ? t('order.processing') : undefined)

  // The gateway answers by webhook: ask again until the order leaves PENDING.
  useEffect(() => {
    if (!pending) return
    const id = setTimeout(query.reload, POLL_MS)
    return () => clearTimeout(id)
  }, [pending, order, query.reload])

  if (query.status === 'error' && !order) return <ErrorState message={errorText(query.error.code)} onRetry={query.reload} />
  if (!order) return <Loading />

  if (order.status === 'FAILED' && order.attempt === 1) {
    return <Navigate to={`/reservas/${order.reservationId}`} replace state={{ declined: true }} />
  }

  if (order.status === 'PENDING') {
    return (
      <section className="page page--center" aria-busy="true">
        <span className="ring" aria-hidden="true" />
        <h1 className="h2" role="status">{t('order.processing')}</h1>
        <p className="muted">{t('order.safe')}</p>
        <p className="card chip--static">{price(order.amount)}</p>
        <ButtonLink to="/reservas" variant="quiet">{t('order.later')}</ButtonLink>
      </section>
    )
  }

  if (order.status === 'PAID') {
    return (
      <section className="page page--center">
        <span className="success-mark" aria-hidden="true"><Icon name="check" size={34} /></span>
        <h1 className="h2">{t('order.paid')}</h1>
        <p className="muted">{t('order.paidText', { event: order.tickets[0]?.eventName ?? '' })}</p>
        <div className="stack stack--narrow">
          <ButtonLink to="/entradas" block>{t('order.seeTickets')}</ButtonLink>
          <ButtonLink to="/" variant="quiet" block>{t('order.toCatalog')}</ButtonLink>
        </div>
      </section>
    )
  }

  const refunded = order.status === 'REFUNDED'
  return (
    <section className="page page--center">
      <Icon name={refunded ? 'refresh' : 'seat'} size={40} className="state__icon" />
      <h1 className="h2">{refunded ? t('order.refunded') : t('order.released')}</h1>
      <p className="muted">{refunded ? t('order.refundedText') : t('order.releasedText')}</p>
      <div className="stack stack--narrow">
        <ButtonLink to={`/eventos/${order.eventId}/plazas`} block>{t('order.chooseOther')}</ButtonLink>
        <ButtonLink to="/" variant="quiet" block>{t('order.toCatalog')}</ButtonLink>
      </div>
    </section>
  )
}
