import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'

import { useSession } from '../api/session'
import type { Role } from '../api/types'
import { homePath } from '../lib/home'
import { ForbiddenPage } from './pages/ForbiddenPage'

export function GuestOnly({ children }: { children: ReactNode }) {
  const user = useSession((state) => state.user)
  if (user?.role) {
    return <Navigate to={homePath(user.role)} replace />
  }
  return children
}

export function RequireAuth({ children }: { children: ReactNode }) {
  const user = useSession((state) => state.user)
  const location = useLocation()
  if (!user) {
    const next = location.pathname + location.search
    return <Navigate to={`/login?next=${encodeURIComponent(next)}`} replace />
  }
  return children
}

export function RoleGuard({ roles, children }: { roles: Role[]; children: ReactNode }) {
  const user = useSession((state) => state.user)
  if (!user?.role || !roles.includes(user.role)) {
    return <ForbiddenPage />
  }
  return children
}
