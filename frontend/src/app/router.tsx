import { Spin } from 'antd'
import { lazy, Suspense, type ReactNode } from 'react'
import { createBrowserRouter, Navigate } from 'react-router'

import { useSession } from '../api/session'
import { LoginPage } from '../features/auth/LoginPage'
import { RegisterPage } from '../features/auth/RegisterPage'

const UsersPage = lazy(() =>
  import('../features/admin/UsersPage').then((module) => ({ default: module.UsersPage })),
)
const GroupsPage = lazy(() =>
  import('../features/admin/GroupsPage').then((module) => ({ default: module.GroupsPage })),
)
const CategoriesPage = lazy(() =>
  import('../features/admin/CategoriesPage').then((module) => ({ default: module.CategoriesPage })),
)
const SlaPage = lazy(() =>
  import('../features/admin/SlaPage').then((module) => ({ default: module.SlaPage })),
)
const CalendarPage = lazy(() =>
  import('../features/admin/CalendarPage').then((module) => ({ default: module.CalendarPage })),
)
const SettingsPage = lazy(() =>
  import('../features/admin/SettingsPage').then((module) => ({ default: module.SettingsPage })),
)
const KnowledgeListPage = lazy(() =>
  import('../features/knowledge/KnowledgeListPage').then((module) => ({
    default: module.KnowledgeListPage,
  })),
)
const KnowledgeArticlePage = lazy(() =>
  import('../features/knowledge/KnowledgeArticlePage').then((module) => ({
    default: module.KnowledgeArticlePage,
  })),
)
const KnowledgeEditorPage = lazy(() =>
  import('../features/knowledge/KnowledgeEditorPage').then((module) => ({
    default: module.KnowledgeEditorPage,
  })),
)
const DashboardPage = lazy(() =>
  import('../features/reports/DashboardPage').then((module) => ({ default: module.DashboardPage })),
)
const ReportsPage = lazy(() =>
  import('../features/reports/ReportsPage').then((module) => ({ default: module.ReportsPage })),
)
import { NewTicketPage } from '../features/tickets/NewTicketPage'
import { QueuePage } from '../features/tickets/QueuePage'
import { TicketPage } from '../features/tickets/TicketPage'
import { TicketsPage } from '../features/tickets/TicketsPage'
import { homePath } from '../lib/home'
import { GuestOnly, RequireAuth, RoleGuard } from './guards'
import { AppLayout } from './layout/AppLayout'
import { NotFoundPage } from './pages/NotFoundPage'

function LazyPage({ children }: { children: ReactNode }) {
  return <Suspense fallback={<Spin size="large" />}>{children}</Suspense>
}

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
        path: 'dashboard',
        element: (
          <RoleGuard roles={['SUPERVISOR', 'ADMIN']}>
            <LazyPage>
              <DashboardPage />
            </LazyPage>
          </RoleGuard>
        ),
      },
      {
        path: 'reports',
        element: (
          <RoleGuard roles={['SUPERVISOR', 'ADMIN']}>
            <LazyPage>
              <ReportsPage />
            </LazyPage>
          </RoleGuard>
        ),
      },

      {
        path: 'kb',
        element: (
          <LazyPage>
            <KnowledgeListPage />
          </LazyPage>
        ),
      },
      {
        path: 'kb/:id',
        element: (
          <LazyPage>
            <KnowledgeArticlePage />
          </LazyPage>
        ),
      },
      {
        path: 'kb/new',
        element: (
          <RoleGuard roles={['AGENT', 'SUPERVISOR']}>
            <LazyPage>
              <KnowledgeEditorPage />
            </LazyPage>
          </RoleGuard>
        ),
      },
      {
        path: 'kb/:id/edit',
        element: (
          <RoleGuard roles={['AGENT', 'SUPERVISOR']}>
            <LazyPage>
              <KnowledgeEditorPage />
            </LazyPage>
          </RoleGuard>
        ),
      },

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
            <LazyPage>
              <UsersPage />
            </LazyPage>
          </RoleGuard>
        ),
      },
      {
        path: 'admin/groups',
        element: (
          <RoleGuard roles={['ADMIN']}>
            <LazyPage>
              <GroupsPage />
            </LazyPage>
          </RoleGuard>
        ),
      },
      {
        path: 'admin/categories',
        element: (
          <RoleGuard roles={['ADMIN']}>
            <LazyPage>
              <CategoriesPage />
            </LazyPage>
          </RoleGuard>
        ),
      },
      {
        path: 'admin/sla',
        element: (
          <RoleGuard roles={['ADMIN']}>
            <LazyPage>
              <SlaPage />
            </LazyPage>
          </RoleGuard>
        ),
      },
      {
        path: 'admin/calendar',
        element: (
          <RoleGuard roles={['ADMIN']}>
            <LazyPage>
              <CalendarPage />
            </LazyPage>
          </RoleGuard>
        ),
      },
      {
        path: 'admin/settings',
        element: (
          <RoleGuard roles={['ADMIN']}>
            <LazyPage>
              <SettingsPage />
            </LazyPage>
          </RoleGuard>
        ),
      },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
])
