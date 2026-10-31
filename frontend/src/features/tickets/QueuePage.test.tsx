import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import { createMemoryRouter, RouterProvider } from 'react-router'

import { useSession } from '../../api/session'
import { QueuePage } from './QueuePage'

const server = setupServer()
const seen: string[] = []

beforeAll(() => server.listen())
afterEach(() => {
  server.resetHandlers()
  seen.length = 0
  useSession.getState().clear()
})
afterAll(() => server.close())

describe('очередь', () => {
  it('кладёт scope и повторяющийся status в адрес и в запрос', async () => {
    useSession.setState({ accessToken: 't', user: { id: 2, role: 'AGENT', fullName: 'Агент' } })
    server.use(
      http.get('*/api/v1/categories', () => HttpResponse.json([])),
      http.get('*/api/v1/tickets', ({ request }) => {
        seen.push(request.url)
        return HttpResponse.json({
          content: [],
          page: 0,
          size: 20,
          totalElements: 0,
          totalPages: 0,
        })
      }),
    )
    const router = createMemoryRouter([{ path: '/queue', element: <QueuePage /> }], {
      initialEntries: ['/queue?scope=group&status=NEW&status=ASSIGNED'],
    })
    render(
      <QueryClientProvider
        client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
      >
        <RouterProvider router={router} />
      </QueryClientProvider>,
    )
    expect(await screen.findByText('В этой очереди обращений нет.')).toBeInTheDocument()
    const first = new URL(seen[0]!)
    expect(first.searchParams.get('scope')).toBe('group')
    expect(first.searchParams.getAll('status')).toEqual(['NEW', 'ASSIGNED'])

    const user = userEvent.setup()
    await user.click(screen.getByRole('tab', { name: 'Неназначенные' }))
    expect(router.state.location.search).toContain('scope=unassigned')
    expect(router.state.location.search).toContain('status=NEW')
    expect(router.state.location.search).toContain('status=ASSIGNED')
    const last = new URL(seen.at(-1)!)
    expect(last.searchParams.get('scope')).toBe('unassigned')
    expect(last.searchParams.getAll('status')).toEqual(['NEW', 'ASSIGNED'])
  })
})
