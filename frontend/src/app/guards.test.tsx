import { render, screen } from '@testing-library/react'
import type { ReactElement } from 'react'
import { beforeEach, describe, expect, it } from 'vitest'
import { createMemoryRouter, RouterProvider } from 'react-router'

import { useSession } from '../api/session'
import { RequireAuth, RoleGuard } from './guards'

function renderPath(path: string, element: ReactElement) {
  const router = createMemoryRouter(
    [
      { path, element },
      { path: '/login', element: <div>Страница входа</div> },
    ],
    { initialEntries: [path] },
  )
  render(<RouterProvider router={router} />)
}

describe('RoleGuard', () => {
  beforeEach(() => useSession.getState().clear())

  it('гость уходит на вход', () => {
    renderPath(
      '/queue',
      <RequireAuth>
        <div>Очередь</div>
      </RequireAuth>,
    )
    expect(screen.getByText('Страница входа')).toBeInTheDocument()
  })

  it('клиент на странице администратора видит 403', () => {
    useSession.setState({ accessToken: 't', user: { id: 4, role: 'CLIENT', fullName: 'Клиент' } })
    renderPath(
      '/admin/users',
      <RequireAuth>
        <RoleGuard roles={['ADMIN']}>
          <div>Пользователи</div>
        </RoleGuard>
      </RequireAuth>,
    )
    expect(screen.getByText('Недостаточно прав')).toBeInTheDocument()
  })

  it('агент открывает очередь', () => {
    useSession.setState({ accessToken: 't', user: { id: 2, role: 'AGENT', fullName: 'Агент' } })
    renderPath(
      '/queue',
      <RequireAuth>
        <RoleGuard roles={['AGENT', 'SUPERVISOR', 'ADMIN']}>
          <div>Очередь</div>
        </RoleGuard>
      </RequireAuth>,
    )
    expect(screen.getByText('Очередь')).toBeInTheDocument()
  })
})
