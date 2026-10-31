import { describe, expect, it } from 'vitest'

import { dueHint } from './format'

describe('dueHint', () => {
  it('для решённых, закрытых и отменённых обращений не считает относительный срок', () => {
    const due = '2020-01-01T00:00:00Z'
    expect(dueHint(due, null, 'RESOLVED')).toBe('—')
    expect(dueHint(due, null, 'CLOSED')).toBe('—')
    expect(dueHint(due, '2020-01-02T00:00:00Z', 'CANCELLED')).toBe('—')
  })

  it('для открытого обращения с паузой пишет, что ждём клиента', () => {
    expect(dueHint('2099-01-01T00:00:00Z', '2026-03-02T08:00:00Z', 'WAITING_CUSTOMER')).toBe(
      'Пауза: ждём клиента',
    )
  })
})
