import { describe, expect, it } from 'vitest'

import { awaitingRouting } from './TicketPage'

describe('awaitingRouting', () => {
  const now = Date.parse('2026-11-16T09:00:00Z')

  it('новое обращение без исполнителя моложе двух минут ждёт маршрутизации', () => {
    expect(awaitingRouting({ status: 'NEW', createdAt: '2026-11-16T08:59:10Z' }, now)).toBe(true)
  })

  it('не ждёт: назначено, старше двух минут, другой статус, нет данных', () => {
    expect(
      awaitingRouting({ status: 'NEW', assigneeId: 2, createdAt: '2026-11-16T08:59:10Z' }, now),
    ).toBe(false)
    expect(awaitingRouting({ status: 'NEW', createdAt: '2026-11-16T08:57:59Z' }, now)).toBe(false)
    expect(awaitingRouting({ status: 'ASSIGNED', createdAt: '2026-11-16T08:59:10Z' }, now)).toBe(
      false,
    )
    expect(awaitingRouting(undefined, now)).toBe(false)
  })
})
