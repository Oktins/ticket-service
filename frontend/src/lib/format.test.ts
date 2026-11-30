import { describe, expect, it } from 'vitest'

import { dueHint, fromNow, subjectFromQuestion } from './format'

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

describe('fromNow', () => {
  const now = '2026-11-16T09:00:00Z'

  it('пишет относительное время по-русски', () => {
    expect(fromNow('2026-11-16T08:55:00Z', now)).toBe('5 минут назад')
    expect(fromNow('2026-11-16T06:00:00Z', now)).toBe('3 часа назад')
    expect(fromNow('2026-11-14T09:00:00Z', now)).toBe('2 дня назад')
    expect(fromNow(null, now)).toBe('')
  })
})

describe('subjectFromQuestion', () => {
  it('короткий вопрос берётся целиком, пробелы схлопываются', () => {
    expect(subjectFromQuestion('  Не  приходит\nпочта ')).toBe('Не приходит почта')
  })

  it('длинный вопрос обрезается по границе слова без хвостовых знаков', () => {
    const question =
      'Не работает VPN из дома, клиент пишет «сервер недоступен», хотя интернет есть и вчера всё подключалось нормально'
    const subject = subjectFromQuestion(question)

    expect(subject.length).toBeLessThanOrEqual(100)
    expect(subject).toBe(
      'Не работает VPN из дома, клиент пишет «сервер недоступен», хотя интернет есть и вчера всё',
    )
    expect(question.startsWith(subject)).toBe(true)
  })

  it('одно слово длиннее лимита режется по лимиту', () => {
    expect(subjectFromQuestion('я'.repeat(150))).toHaveLength(100)
  })
})
