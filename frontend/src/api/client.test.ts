import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'

import { api, setUnauthorizedHandler } from './client'
import { useSession } from './session'
import { ApiError } from './types'

const server = setupServer()

beforeAll(() => {
  setUnauthorizedHandler(() => undefined)
  server.listen()
})
afterEach(() => {
  server.resetHandlers()
  useSession.getState().clear()
})
afterAll(() => server.close())

describe('api client', () => {
  it('несколько 401 вызывают один refresh и повторяют запросы', async () => {
    let refreshes = 0
    useSession.setState({ accessToken: 'expired', user: { id: 1, role: 'CLIENT' } })
    server.use(
      http.post('http://localhost:3000/api/v1/auth/refresh', () => {
        refreshes += 1
        return HttpResponse.json({
          accessToken: 'fresh',
          expiresIn: 900,
          user: { id: 1, role: 'CLIENT', fullName: 'Клиент', email: 'c@ticketflow.test' },
        })
      }),
      http.get('http://localhost:3000/api/v1/tickets', ({ request }) => {
        if (request.headers.get('authorization') !== 'Bearer fresh') {
          return new HttpResponse(null, { status: 401 })
        }
        return HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })
      }),
    )

    const results = await Promise.all([api('/tickets'), api('/tickets'), api('/tickets')])
    expect(refreshes).toBe(1)
    expect(results).toHaveLength(3)
    expect(useSession.getState().accessToken).toBe('fresh')
  })

  it('повторный 401 после refresh очищает сессию', async () => {
    useSession.setState({ accessToken: 'expired', user: { id: 1, role: 'CLIENT' } })
    server.use(
      http.post('http://localhost:3000/api/v1/auth/refresh', () => new HttpResponse(null, { status: 401 })),
      http.get('http://localhost:3000/api/v1/tickets', () => new HttpResponse(null, { status: 401 })),
    )

    await expect(api('/tickets')).rejects.toBeInstanceOf(ApiError)
    expect(useSession.getState().accessToken).toBeNull()
    expect(useSession.getState().user).toBeNull()
  })

  it('разбирает Problem Details и ошибки полей', async () => {
    server.use(
      http.post('http://localhost:3000/api/v1/auth/login', () =>
        HttpResponse.json(
          {
            status: 400,
            code: 'VALIDATION_ERROR',
            detail: 'Проверьте поля',
            errors: [{ field: 'email', message: 'Некорректный e-mail' }],
            traceId: 'abc',
          },
          { status: 400 },
        ),
      ),
    )

    const error = await api('/auth/login', { method: 'POST', body: { email: 'bad', password: 'x' } }).catch(
      (caught: unknown) => caught,
    )
    expect(error).toBeInstanceOf(ApiError)
    const apiError = error as ApiError
    expect(apiError.detail).toBe('Проверьте поля')
    expect(apiError.code).toBe('VALIDATION_ERROR')
    expect(apiError.errors).toEqual([{ field: 'email', message: 'Некорректный e-mail' }])
    expect(apiError.traceId).toBe('abc')
  })
})
