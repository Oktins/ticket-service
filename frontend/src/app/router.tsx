import { createBrowserRouter, Navigate } from 'react-router'

import { useSession } from '../api/session'
import { LoginPage } from '../features/auth/LoginPage'
import { RegisterPage } from '../features/auth/RegisterPage'
import { CategoriesPage } from '../features/admin/CategoriesPage'
import { CalendarPage } from '../features/admin/CalendarPage'
import { GroupsPage } from '../features/admin/GroupsPage'
import { SettingsPage } from '../features/admin/SettingsPage'
import { SlaPage } from '../features/admin/SlaPage'
import { UsersPage } from '../features/admin/UsersPage'
import { NewTicketPage } from '../features/tickets/NewTicketPage'
import { QueuePage } from '../features/tickets/QueuePage'
import { TicketPage } from '../features/tickets/TicketPage'
import { TicketsPage } from '../features/tickets/TicketsPage'
import { homePath } from '../lib/home'
import { GuestOnly, RequireAuth, RoleGuard } from './guards'
import { AppLayout } from './layout/AppLayout'
import { NotFoundPage } from './pages/NotFoundPage'

function HomeRedirect() {
  const role = useSession((state) => state.user?.role)
  return <Navigate to={homePath(role)} replace />
}

export const router = createBrowserRouter([
  {
    path: '/login',
    element: (
      <GuestOnly>
        <LoginPage />
      </GuestOnly>
    ),
  },
  {
    path: '/register',
    element: (
      <GuestOnly>
        <RegisterPage />
      </GuestOnly>
    ),
  },
  {
    path: '/',
    element: (
      <RequireAuth>
        <AppLayout />
      </RequireAuth>
    ),
    children: [
      { index: true, element: <HomeRedirect /> },
      {
        path: 'tickets',
        element: (
          <RoleGuard roles={['CLIENT']}>
            <TicketsPage />
          </RoleGuard>
        ),
      },
      {
        path: 'tickets/new',
        element: (
          <RoleGuard roles={['CLIENT']}>
            <NewTicketPage />
          </RoleGuard>
        ),
      },
      {
        path: 'tickets/:id',
        element: (
          <RoleGuard roles={['CLIENT', 'AGENT', 'SUPERVISOR', 'ADMIN']}>
            <TicketPage />
          </RoleGuard>
        ),
      },
      {
        path: 'queue',
        element: (
          <RoleGuard roles={['AGENT', 'SUPERVISOR', 'ADMIN']}>
            <QueuePage />
          </RoleGuard>
        ),
      },
      {
        path: 'admin/users',
        element: (
          <RoleGuard roles={['ADMIN']}>
            <UsersPage />
          </RoleGuard>
        ),
      },
      {
        path: 'admin/groups',
        element: (
          <RoleGuard roles={['ADMIN']}>
            <GroupsPage />
          </RoleGuard>
        ),
      },
      {
        path: 'admin/categories',
        element: (
          <RoleGuard roles={['ADMIN']}>
            <CategoriesPage />
          </RoleGuard>
        ),
      },
      {
        path: 'admin/sla',
        element: (
          <RoleGuard roles={['ADMIN']}>
            <SlaPage />
          </RoleGuard>
        ),
      },
      {
        path: 'admin/calendar',
        element: (
          <RoleGuard roles={['ADMIN']}>
            <CalendarPage />
          </RoleGuard>
        ),
      },
      {
        path: 'admin/settings',
        element: (
          <RoleGuard roles={['ADMIN']}>
            <SettingsPage />
          </RoleGuard>
        ),
      },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
])
