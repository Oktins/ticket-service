import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import type { ReactElement } from 'react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import { createMemoryRouter, RouterProvider } from 'react-router'

import { useSession } from '../../api/session'
import { LoginPage } from './LoginPage'
import { RegisterPage } from './RegisterPage'

const server = setupServer()

beforeAll(() => server.listen())
afterEach(() => {
  server.resetHandlers()
  useSession.getState().clear()
})
afterAll(() => server.close())

function renderAt(
  path: string,
  element: ReactElement,
  extra: { path: string; element: ReactElement }[] = [],
) {
  const router = createMemoryRouter([{ path, element }, ...extra], { initialEntries: [path] })
  render(
    <QueryClientProvider client={new QueryClient()}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
  return router
}

describe('формы входа и регистрации', () => {
  it('пароль без цифры не проходит регистрацию', async () => {
    const user = userEvent.setup()
    renderAt('/register', <RegisterPage />)
    await user.type(screen.getByLabelText('ФИО'), 'Иван Иванов')
    await user.type(screen.getByLabelText('E-mail'), 'ivan@ticketflow.test')
    await user.type(screen.getByLabelText('Пароль'), 'толькобуквы')
    await user.type(screen.getByLabelText('Повтор пароля'), 'толькобуквы')
    await user.click(screen.getByRole('button', { name: 'Создать учётную запись' }))
    expect(await screen.findByText(/минимум одну букву и одну цифру/)).toBeInTheDocument()
  })

  it('короткое ФИО не проходит регистрацию', async () => {
    const user = userEvent.setup()
    renderAt('/register', <RegisterPage />)
    await user.type(screen.getByLabelText('ФИО'), 'А')
    await user.type(screen.getByLabelText('E-mail'), 'ivan@ticketflow.test')
    await user.type(screen.getByLabelText('Пароль'), 'Secret12')
    await user.type(screen.getByLabelText('Повтор пароля'), 'Secret12')
    await user.click(screen.getByRole('button', { name: 'Создать учётную запись' }))
    expect(await screen.findByText(/от 2 до 150/)).toBeInTheDocument()
  })

  it('несовпадающий повтор пароля отклоняется', async () => {
    const user = userEvent.setup()
    renderAt('/register', <RegisterPage />)
    await user.type(screen.getByLabelText('ФИО'), 'Иван Иванов')
    await user.type(screen.getByLabelText('E-mail'), 'ivan@ticketflow.test')
    await user.type(screen.getByLabelText('Пароль'), 'Secret12')
    await user.type(screen.getByLabelText('Повтор пароля'), 'Secret13')
    await user.click(screen.getByRole('button', { name: 'Создать учётную запись' }))
    expect(await screen.findByText('Пароли не совпадают')).toBeInTheDocument()
  })

  it('после входа агент попадает в очередь', async () => {
    server.use(
      http.post('*/api/v1/auth/login', () =>
        HttpResponse.json({
          accessToken: 'token',
          expiresIn: 900,
          user: { id: 2, role: 'AGENT', fullName: 'Агент', email: 'agent@ticketflow.test' },
        }),
      ),
    )
    const user = userEvent.setup()
    const router = renderAt('/login', <LoginPage />, [
      { path: '/queue', element: <div>Очередь агента</div> },
    ])
    await user.type(screen.getByLabelText('E-mail'), 'agent@ticketflow.test')
    await user.type(screen.getByLabelText('Пароль'), 'Demo1234!')
    await user.click(screen.getByRole('button', { name: 'Войти' }))
    expect(await screen.findByText('Очередь агента')).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/queue')
  })
})
