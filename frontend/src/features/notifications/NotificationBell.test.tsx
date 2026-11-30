import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'

import { renderWithProviders } from '../../test/render'
import { NotificationBell } from './NotificationBell'

const server = setupServer()
const calls: string[] = []
let unread = 2

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  calls.length = 0
  unread = 2
})
afterAll(() => server.close())

function serve() {
  server.use(
    http.get('*/api/v1/notifications/unread-count', () => HttpResponse.json({ count: unread })),
    http.get('*/api/v1/notifications', ({ request }) => {
      calls.push(`list size=${new URL(request.url).searchParams.get('size')}`)
      return HttpResponse.json({
        content: [
          {
            id: 11,
            ticketId: 7,
            type: 'TICKET_ASSIGNED',
            title: 'TF-000007: назначено вам',
            message: 'Обращение TF-000007 назначено вам. Приоритет: HIGH.',
            read: unread === 0,
            createdAt: new Date(Date.now() - 5 * 60 * 1000).toISOString(),
          },
          {
            id: 10,
            ticketId: 6,
            type: 'NEW_COMMENT',
            title: 'TF-000006: новый комментарий',
            message: 'Клиент ответил в обращении TF-000006.',
            read: true,
            createdAt: new Date(Date.now() - 3 * 60 * 60 * 1000).toISOString(),
          },
        ],
        page: 0,
        size: 10,
        totalElements: 2,
        totalPages: 1,
      })
    }),
    http.post('*/api/v1/notifications/read-all', () => {
      calls.push('read-all')
      unread = 0
      return HttpResponse.json({ updated: 2 })
    }),
    http.post('*/api/v1/notifications/11/read', () => {
      calls.push('read 11')
      unread = 1
      return HttpResponse.json({ id: 11, read: true })
    }),
  )
}

describe('колокольчик уведомлений', () => {
  it('показывает число непрочитанных и список последних десяти с относительным временем', async () => {
    serve()
    renderWithProviders(<NotificationBell />)

    const bell = await screen.findByRole('button', { name: 'Уведомления, непрочитанных: 2' })
    expect(screen.getByTitle('2')).toBeInTheDocument()
    await userEvent.click(bell)

    expect(await screen.findByText('TF-000007: назначено вам')).toBeInTheDocument()
    expect(
      screen.getByText('Обращение TF-000007 назначено вам. Приоритет: HIGH.'),
    ).toBeInTheDocument()
    expect(screen.getByText('5 минут назад')).toBeInTheDocument()
    expect(screen.getByText('3 часа назад')).toBeInTheDocument()
    expect(calls).toContain('list size=10')
  })

  it('«Прочитать все» отмечает уведомления и обнуляет счётчик', async () => {
    serve()
    renderWithProviders(<NotificationBell />)

    await userEvent.click(
      await screen.findByRole('button', { name: 'Уведомления, непрочитанных: 2' }),
    )
    await userEvent.click(await screen.findByRole('button', { name: 'Прочитать все' }))

    await waitFor(() => expect(calls).toContain('read-all'))
    expect(await screen.findByRole('button', { name: 'Уведомления' })).toBeInTheDocument()
    await waitFor(() =>
      expect(screen.getByRole('button', { name: 'Прочитать все' })).toBeDisabled(),
    )
  })

  it('клик по уведомлению отмечает его прочитанным и открывает обращение', async () => {
    serve()
    renderWithProviders(<NotificationBell />, '/', [
      { path: '/tickets/:id', element: <div>Карточка обращения 7</div> },
    ])

    await userEvent.click(
      await screen.findByRole('button', { name: 'Уведомления, непрочитанных: 2' }),
    )
    await userEvent.click(await screen.findByText('TF-000007: назначено вам'))

    expect(await screen.findByText('Карточка обращения 7')).toBeInTheDocument()
    await waitFor(() => expect(calls).toContain('read 11'))
  })

  it('без уведомлений значка нет, список пуст', async () => {
    unread = 0
    server.use(
      http.get('*/api/v1/notifications/unread-count', () => HttpResponse.json({ count: 0 })),
      http.get('*/api/v1/notifications', () =>
        HttpResponse.json({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0 }),
      ),
    )
    renderWithProviders(<NotificationBell />)

    await userEvent.click(await screen.findByRole('button', { name: 'Уведомления' }))

    expect(await screen.findByText('Уведомлений пока нет')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Прочитать все' })).toBeDisabled()
  })
})
