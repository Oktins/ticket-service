import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'

import { useSession } from '../../api/session'
import { renderWithProviders } from '../../test/render'
import { NewTicketPage } from '../tickets/NewTicketPage'

const server = setupServer()
const feedback: unknown[] = []
const created: unknown[] = []

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  feedback.length = 0
  created.length = 0
  useSession.getState().clear()
})
afterAll(() => server.close())

const QUESTION =
  'Не могу войти в портал после смены пароля: пишет, что пароль неверный, хотя я ввожу его правильно и уже пробовал три раза'

function serve() {
  useSession.setState({ accessToken: 't', user: { id: 5, role: 'CLIENT', fullName: 'Клиент' } })
  server.use(
    http.get('*/api/v1/categories', () => HttpResponse.json([])),
    http.post('*/api/v1/assistant/ask', () =>
      HttpResponse.json({
        suggestionId: 77,
        answer: 'По статье «Сброс пароля»: нажмите «Забыли пароль» на странице входа.',
        suggestCreateTicket: false,
        articles: [
          { id: 15, title: 'Сброс пароля от учётной записи', excerpt: 'Ссылка «Забыли пароль»…' },
          { id: 17, title: 'Двухфакторная аутентификация', excerpt: 'Код вводится после пароля…' },
        ],
      }),
    ),
    http.post('*/api/v1/assistant/answers/77/feedback', async ({ request }) => {
      feedback.push(await request.json())
      return HttpResponse.json({ suggestionId: 77, status: 'REJECTED', helpful: false })
    }),
    http.post('*/api/v1/tickets', async ({ request }) => {
      created.push(await request.json())
      return HttpResponse.json({ ticket: { id: 99, number: 'TF-000099' } }, { status: 201 })
    }),
  )
}

async function ask() {
  await userEvent.type(screen.getByRole('textbox', { name: 'Вопрос ассистенту' }), QUESTION)
  await userEvent.click(screen.getByRole('button', { name: 'Спросить' }))
  await screen.findByText('Ответ ассистента')
}

describe('ассистент клиента', () => {
  it('показывает ответ и статьи базы знаний', async () => {
    serve()
    renderWithProviders(<NewTicketPage />, '/tickets/new')

    expect(screen.getByRole('button', { name: 'Спросить' })).toBeDisabled()
    await ask()

    expect(screen.getByText(/нажмите «Забыли пароль» на странице входа/)).toBeInTheDocument()
    expect(screen.getByText('Сброс пароля от учётной записи')).toBeInTheDocument()
    expect(screen.getByText('Двухфакторная аутентификация')).toBeInTheDocument()
    expect(screen.getByText('Ссылка «Забыли пароль»…')).toBeInTheDocument()
  })

  it('«Не помогло» отправляет оценку и предзаполняет форму; обращение уходит с assistantSuggestionId', async () => {
    serve()
    renderWithProviders(<NewTicketPage />, '/tickets/new', [
      { path: '/tickets/:id', element: <div>Карточка обращения</div> },
    ])
    await ask()

    await userEvent.click(screen.getByRole('button', { name: 'Не помогло — создать обращение' }))

    await waitFor(() => expect(feedback).toEqual([{ helpful: false }]))
    const subject = screen.getByRole('textbox', { name: 'Тема' })
    await waitFor(() =>
      expect(subject).toHaveValue(
        'Не могу войти в портал после смены пароля: пишет, что пароль неверный, хотя я ввожу его правильно и',
      ),
    )
    expect(screen.getByRole('textbox', { name: 'Описание' })).toHaveValue(QUESTION)

    await userEvent.click(screen.getByRole('button', { name: 'Создать' }))
    await waitFor(() =>
      expect(created).toEqual([
        {
          subject:
            'Не могу войти в портал после смены пароля: пишет, что пароль неверный, хотя я ввожу его правильно и',
          description: QUESTION,
          categoryId: null,
          assistantSuggestionId: 77,
        },
      ]),
    )
    expect(await screen.findByText('Карточка обращения')).toBeInTheDocument()
  })

  it('«Помогло» благодарит и ведёт к списку обращений; форма не меняется', async () => {
    serve()
    renderWithProviders(<NewTicketPage />, '/tickets/new')
    await ask()

    await userEvent.click(screen.getByRole('button', { name: 'Помогло' }))

    expect(await screen.findByText('Рады, что помогло!')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Мои обращения' })).toHaveAttribute('href', '/tickets')
    expect(screen.getByRole('textbox', { name: 'Тема' })).toHaveValue('')
    expect(feedback).toEqual([{ helpful: true }])
  })

  it('ответ 503: предлагает создать обращение', async () => {
    serve()
    server.use(
      http.post('*/api/v1/assistant/ask', () =>
        HttpResponse.json({ status: 503, code: 'AI_UNAVAILABLE', detail: 'x' }, { status: 503 }),
      ),
    )
    renderWithProviders(<NewTicketPage />, '/tickets/new')

    await userEvent.type(screen.getByRole('textbox', { name: 'Вопрос ассистенту' }), QUESTION)
    await userEvent.click(screen.getByRole('button', { name: 'Спросить' }))

    expect(
      await screen.findByText('ИИ-ассистент недоступен, создайте обращение'),
    ).toBeInTheDocument()
  })
})
