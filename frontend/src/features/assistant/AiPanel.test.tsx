import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'

import type { AiSuggestion, AiSuggestionStatus, TicketSummary } from '../../api/types'
import { renderWithProviders } from '../../test/render'
import { AiPanel } from './AiPanel'

const server = setupServer()
const decisions: unknown[] = []

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  decisions.length = 0
})
afterAll(() => server.close())

const ticket: TicketSummary = { id: 7, version: 3, status: 'ASSIGNED', assigneeId: 2 }

function suggestion(status: AiSuggestionStatus, extra: Partial<AiSuggestion> = {}): AiSuggestion {
  return {
    id: 41,
    ticketId: 7,
    type: 'CLASSIFICATION',
    status,
    suggestedCategoryId: 2,
    suggestedCategoryName: 'Сеть и интернет',
    suggestedPriority: 'HIGH',
    sentiment: 'NEGATIVE',
    summary: 'Не подключается VPN из дома',
    confidence: 0.92,
    provider: 'mock',
    model: 'mock-keywords-v1',
    ...extra,
  }
}

function serve(items: AiSuggestion[]) {
  server.use(
    http.get('*/api/v1/tickets/7/ai-suggestions', () => HttpResponse.json(items)),
    http.get('*/api/v1/categories', () =>
      HttpResponse.json([
        { id: 1, name: 'Доступ и учётные записи' },
        { id: 2, name: 'Сеть и интернет' },
      ]),
    ),
    http.post('*/api/v1/ai-suggestions/41/decision', async ({ request }) => {
      decisions.push(await request.json())
      return HttpResponse.json(suggestion('ACCEPTED'))
    }),
  )
}

describe('ИИ-панель', () => {
  it('показывает резюме, тональность, категорию, приоритет, уверенность и модель', async () => {
    serve([suggestion('APPLIED')])
    renderWithProviders(<AiPanel ticket={ticket} analysing={false} />)

    expect(await screen.findByText('Не подключается VPN из дома')).toBeInTheDocument()
    expect(screen.getByText('Применено автоматически')).toBeInTheDocument()
    expect(screen.getByText('Негативная')).toBeInTheDocument()
    expect(screen.getByText('Сеть и интернет')).toBeInTheDocument()
    expect(screen.getByText('Высокий')).toBeInTheDocument()
    expect(screen.getByText('92%')).toBeInTheDocument()
    expect(screen.getByText('mock · mock-keywords-v1')).toBeInTheDocument()
  })

  it.each([
    ['APPLIED', 'Применено автоматически', true],
    ['PENDING', 'Ожидает решения', true],
    ['ACCEPTED', 'Принято', false],
    ['MODIFIED', 'Изменено', false],
    ['REJECTED', 'Отклонено', false],
  ] as const)('статус %s: подпись «%s», кнопки решения: %s', async (status, label, buttons) => {
    serve([suggestion(status)])
    renderWithProviders(<AiPanel ticket={ticket} analysing={false} />)

    expect(await screen.findByText(label)).toBeInTheDocument()
    for (const name of ['Принять', 'Изменить', 'Отклонить']) {
      expect(screen.queryAllByRole('button', { name })).toHaveLength(buttons ? 1 : 0)
    }
  })

  it('статус FAILED: просит указать категорию вручную, кнопок нет', async () => {
    serve([suggestion('FAILED', { summary: undefined, suggestedCategoryName: undefined })])
    renderWithProviders(<AiPanel ticket={ticket} analysing={false} />)

    expect(await screen.findByText('Ошибка ИИ')).toBeInTheDocument()
    expect(
      screen.getByText('ИИ не смог классифицировать обращение, укажите категорию вручную'),
    ).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Принять' })).not.toBeInTheDocument()
  })

  it('без подсказки: пока идёт анализ — сообщение об анализе, иначе — что анализа нет', async () => {
    serve([{ id: 50, type: 'REPLY_DRAFT', status: 'PENDING' }])
    const first = renderWithProviders(<AiPanel ticket={ticket} analysing />)
    expect(await screen.findByText('Ассистент анализирует обращение…')).toBeInTheDocument()
    first.unmount()

    renderWithProviders(<AiPanel ticket={ticket} analysing={false} />)
    expect(await screen.findByText('ИИ-анализа по этому обращению нет.')).toBeInTheDocument()
  })

  it('«Принять» и «Отклонить» отправляют решение с версией обращения', async () => {
    serve([suggestion('PENDING')])
    renderWithProviders(<AiPanel ticket={ticket} analysing={false} />)

    await userEvent.click(await screen.findByRole('button', { name: 'Принять' }))
    await waitFor(() => expect(decisions).toEqual([{ decision: 'ACCEPT', version: 3 }]))
    await userEvent.click(screen.getByRole('button', { name: 'Отклонить' }))
    await waitFor(() => expect(decisions[1]).toEqual({ decision: 'REJECT', version: 3 }))
  })

  it('«Изменить» открывает окно с предложенными значениями и отправляет MODIFY', async () => {
    serve([suggestion('APPLIED')])
    renderWithProviders(<AiPanel ticket={ticket} analysing={false} />)

    await userEvent.click(await screen.findByRole('button', { name: 'Изменить' }))
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByText('Изменить классификацию')).toBeInTheDocument()
    expect(within(dialog).getByText('Высокий')).toBeInTheDocument()
    await userEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }))

    await waitFor(() =>
      expect(decisions).toEqual([
        { decision: 'MODIFY', categoryId: 2, priority: 'HIGH', version: 3 },
      ]),
    )
  })
})
