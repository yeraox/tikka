import { lazy } from 'react'
import type { RouteObject } from 'react-router'
import { Layout } from '../components/Layout'
import { ForBuyers } from '../features/auth/ForBuyers'
import { RequireAuth } from '../features/auth/RequireAuth'
import { NotFoundPage } from '../pages/ErrorPages'

const CatalogPage = lazy(() => import('../pages/CatalogPage'))
const EventPage = lazy(() => import('../pages/EventPage'))
const AccessPage = lazy(() => import('../pages/AccessPage'))
const PreferencesPage = lazy(() => import('../pages/PreferencesPage'))
const SeatsPage = lazy(() => import('../pages/SeatsPage'))
const ReservationPage = lazy(() => import('../pages/ReservationPage'))
const OrderPage = lazy(() => import('../pages/OrderPage'))
const MyReservationsPage = lazy(() => import('../pages/MyReservationsPage'))
const TicketsPage = lazy(() => import('../pages/TicketsPage'))
const TicketDetailPage = lazy(() => import('../pages/TicketDetailPage'))
const OrganizerEventsPage = lazy(() => import('../pages/organizer/OrganizerEventsPage'))
const EventFormPage = lazy(() => import('../pages/organizer/EventFormPage'))
const ReviewPage = lazy(() => import('../pages/admin/ReviewPage'))
const OrganizersPage = lazy(() => import('../pages/admin/OrganizersPage'))

/** URLs in Spanish, as in the phase plan (docs/fases/fase-10.md). */
export const routes: RouteObject[] = [
  {
    element: <Layout />,
    children: [
      {
        element: <ForBuyers />,
        children: [
          { index: true, element: <CatalogPage /> },
          { path: 'eventos/:eventId', element: <EventPage /> },
        ],
      },
      { path: 'acceso', element: <AccessPage /> },
      {
        element: <RequireAuth roles={['BUYER']} />,
        children: [
          { path: 'eventos/:eventId/preferencias', element: <PreferencesPage /> },
          { path: 'eventos/:eventId/plazas', element: <SeatsPage /> },
          { path: 'reservas', element: <MyReservationsPage /> },
          { path: 'reservas/:reservationId', element: <ReservationPage /> },
          { path: 'pedidos/:orderId', element: <OrderPage /> },
          { path: 'entradas', element: <TicketsPage /> },
          { path: 'entradas/:code', element: <TicketDetailPage /> },
        ],
      },
      {
        element: <RequireAuth roles={['ORGANIZER']} />,
        children: [
          { path: 'organizador', element: <OrganizerEventsPage /> },
          { path: 'organizador/eventos/nuevo', element: <EventFormPage /> },
          { path: 'organizador/eventos/:eventId', element: <EventFormPage /> },
        ],
      },
      {
        element: <RequireAuth roles={['ADMIN']} />,
        children: [
          { path: 'admin', element: <ReviewPage /> },
          { path: 'admin/organizadores', element: <OrganizersPage /> },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]
