import { lazy } from 'react'
import { Navigate, type RouteObject } from 'react-router'
import { Layout } from '../components/Layout'
import { ForBuyers } from '../features/auth/ForBuyers'
import { RequireAuth } from '../features/auth/RequireAuth'
import { BrokenPage, NotFoundPage } from '../pages/ErrorPages'

const CatalogPage = lazy(() => import('../pages/CatalogPage'))
const HomePage = lazy(() => import('../pages/HomePage'))
const VenuePage = lazy(() => import('../pages/VenuePage'))
const PurchasePage = lazy(() => import('../pages/PurchasePage'))
const ChangeDatePage = lazy(() => import('../pages/ChangeDatePage'))
const ProfilePage = lazy(() => import('../pages/ProfilePage'))
const EventPage = lazy(() => import('../pages/EventPage'))
const AccessPage = lazy(() => import('../pages/AccessPage'))
const SignOutPage = lazy(() => import('../pages/SignOutPage'))
const PreferencesPage = lazy(() => import('../pages/PreferencesPage'))
const SeatsPage = lazy(() => import('../pages/SeatsPage'))
const ReservationPage = lazy(() => import('../pages/ReservationPage'))
const OrderPage = lazy(() => import('../pages/OrderPage'))
const TicketsPage = lazy(() => import('../pages/TicketsPage'))
const TicketDetailPage = lazy(() => import('../pages/TicketDetailPage'))
const OrganizerEventsPage = lazy(() => import('../pages/organizer/OrganizerEventsPage'))
const EventFormPage = lazy(() => import('../pages/organizer/EventFormPage'))
const ReviewPage = lazy(() => import('../pages/admin/ReviewPage'))
const PreviewPage = lazy(() => import('../pages/admin/PreviewPage'))
const SystemPage = lazy(() => import('../pages/admin/SystemPage'))
const OrganizersPage = lazy(() => import('../pages/admin/OrganizersPage'))

/** URLs in Spanish, as in the phase plan (docs/fases/fase-10.md). */
export const routes: RouteObject[] = [
  {
    element: <Layout />,
    errorElement: <BrokenPage />,
    children: [{
      // Inside the layout, so the menu is still there to go somewhere else.
      errorElement: <BrokenPage />,
      children: [
      {
        element: <ForBuyers />,
        children: [
          { index: true, element: <HomePage /> },
          { path: 'eventos', element: <CatalogPage /> },
          { path: 'eventos/:eventId/plano', element: <VenuePage /> },
          { path: 'eventos/:eventId', element: <EventPage /> },
        ],
      },
      { path: 'acceso', element: <AccessPage /> },
      { path: 'salir', element: <SignOutPage /> },
      { element: <RequireAuth />, children: [{ path: 'cuenta', element: <ProfilePage /> }] },
      {
        element: <RequireAuth roles={['BUYER']} />,
        children: [
          { path: 'eventos/:eventId/preferencias', element: <PreferencesPage /> },
          { path: 'eventos/:eventId/plazas', element: <SeatsPage /> },
          { path: 'reservas', element: <Navigate to="/" replace /> },
          { path: 'reservas/:reservationId', element: <ReservationPage /> },
          { path: 'pedidos/:orderId', element: <OrderPage /> },
          { path: 'entradas', element: <TicketsPage /> },
          { path: 'entradas/compra/:orderId', element: <PurchasePage /> },
          { path: 'entradas/compra/:orderId/cambiar', element: <ChangeDatePage /> },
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
          { path: 'admin/sistema', element: <SystemPage /> },
          { path: 'admin/eventos/:eventId/vista', element: <PreviewPage /> },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
      ],
    }],
  },
]
