import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'

import { renderWithProviders } from '../../test/render'
import { CommentBox } from './TicketActions'

const server = setupServer()
const sent: unknown[] = []
const decisions: unknown[] = []

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  sent.length = 0
  decisions.length = 0
})
afterAll(() => server.close())

const DRAFT = 'Здравствуйте! Проверьте профиль VPN и перезапустите клиент.'

function serveDraft() {
  server.use(
    http.post('*/api/v1/tickets/7/ai/reply-draft', () =>
      HttpResponse.json(
        {
          id: 55,
          ticketId: 7,
          type: 'REPLY_DRAFT',
          status: 'PENDING',
          generatedText: DRAFT,
          articles: [{ id: 16, title: 'Настройка VPN на рабочем ноутбуке', excerpt: '…' }],
        },
        { status: 201 },
      ),
    ),
    http.post('*/api/v1/tickets/7/comments', async ({ request }) => {
      sent.push(await request.json())
      return HttpResponse.json({ id: 1 }, { status: 201 })
    }),
    http.post('*/api/v1/ai-suggestions/55/decision', async ({ request }) => {
      decisions.push(await request.json())
      return HttpResponse.json({ id: 55, status: 'REJECTED' })
    }),
  )
}

describe('черновик ответа ИИ', () => {
  it('генерация заполняет поле, показывает метку и статьи; отправка передаёт aiSuggestionId', async () => {
    serveDraft()
    renderWithProviders(<CommentBox ticketId={7} staff canDraft />)

    await userEvent.click(screen.getByRole('button', { name: 'Сгенерировать ответ' }))

    const field = await screen.findByDisplayValue(DRAFT)
    expect(screen.getByText('Черновик ИИ')).toBeInTheDocument()
    expect(screen.getByText(/Настройка VPN на рабочем ноутбуке/)).toBeInTheDocument()
    expect(screen.getByRole('switch')).toBeDisabled()
    await userEvent.type(field, ' Спасибо за ожидание.')
    await userEvent.click(screen.getByRole('button', { name: 'Отправить' }))

    await waitFor(() =>
      expect(sent).toEqual([
        { body: `${DRAFT} Спасибо за ожидание.`, visibility: 'PUBLIC', aiSuggestionId: 55 },
      ]),
    )
    await waitFor(() => expect(screen.queryByText('Черновик ИИ')).not.toBeInTheDocument())
    expect(screen.getByRole('textbox', { name: 'Сообщение' })).toHaveValue('')
  })

  it('«Отбросить» отклоняет черновик и очищает поле', async () => {
    serveDraft()
    renderWithProviders(<CommentBox ticketId={7} staff canDraft />)

    await userEvent.click(screen.getByRole('button', { name: 'Сгенерировать ответ' }))
    await screen.findByDisplayValue(DRAFT)
    await userEvent.click(screen.getByRole('button', { name: 'Отбросить' }))

    await waitFor(() => expect(decisions).toEqual([{ decision: 'REJECT' }]))
    await waitFor(() => expect(screen.getByRole('textbox', { name: 'Сообщение' })).toHaveValue(''))
    expect(screen.getByRole('button', { name: 'Сгенерировать ответ' })).toBeInTheDocument()
    expect(sent).toHaveLength(0)
  })

  it('ответ 503: сообщение, что ассистент недоступен, обычный комментарий без aiSuggestionId', async () => {
    server.use(
      http.post('*/api/v1/tickets/7/ai/reply-draft', () =>
        HttpResponse.json(
          { status: 503, code: 'AI_UNAVAILABLE', detail: 'ИИ-ассистент недоступен' },
          { status: 503 },
        ),
      ),
      http.post('*/api/v1/tickets/7/comments', async ({ request }) => {
        sent.push(await request.json())
        return HttpResponse.json({ id: 2 }, { status: 201 })
      }),
    )
    renderWithProviders(<CommentBox ticketId={7} staff canDraft />)

    await userEvent.click(screen.getByRole('button', { name: 'Сгенерировать ответ' }))

    expect(await screen.findByText('ИИ-ассистент недоступен, ответьте вручную')).toBeInTheDocument()
    await userEvent.type(screen.getByRole('textbox', { name: 'Сообщение' }), 'Отвечаю вручную.')
    await userEvent.click(screen.getByRole('button', { name: 'Отправить' }))
    await waitFor(() => expect(sent).toEqual([{ body: 'Отвечаю вручную.', visibility: 'PUBLIC' }]))
  })

  it('кнопки генерации нет у клиента и у закрытого обращения', () => {
    renderWithProviders(<CommentBox ticketId={7} staff={false} />)

    expect(screen.queryByRole('button', { name: 'Сгенерировать ответ' })).not.toBeInTheDocument()
    expect(screen.queryByRole('switch')).not.toBeInTheDocument()
  })
})
