import dayjs from 'dayjs'
import 'dayjs/locale/ru'
import relativeTime from 'dayjs/plugin/relativeTime'
import timezone from 'dayjs/plugin/timezone'
import utc from 'dayjs/plugin/utc'

dayjs.extend(utc)
dayjs.extend(timezone)
dayjs.extend(relativeTime)
dayjs.locale('ru')

export const MINSK = 'Europe/Minsk'

export function formatDateTime(value?: string | null): string {
  if (!value) {
    return '—'
  }
  return dayjs(value).tz(MINSK).format('DD.MM.YYYY HH:mm')
}

export function formatDate(value?: string | null): string {
  if (!value) {
    return '—'
  }
  return dayjs(value).tz(MINSK).format('DD.MM.YYYY')
}

/** Относительное время для уведомлений: «5 минут назад». */
export function fromNow(value?: string | null, now: dayjs.ConfigType = undefined): string {
  if (!value) {
    return ''
  }
  return dayjs(value).from(dayjs(now))
}

/** Тема обращения из вопроса ассистенту: первые слова, не длиннее limit, по границе слова. */
export function subjectFromQuestion(question: string, limit = 100): string {
  const text = question.replace(/\s+/g, ' ').trim()
  if (text.length <= limit) {
    return text
  }
  const cut = text.slice(0, limit + 1)
  const space = cut.lastIndexOf(' ')
  return (space > 0 ? cut.slice(0, space) : text.slice(0, limit)).replace(/[\s,.;:!?—-]+$/, '')
}

const finished = new Set(['RESOLVED', 'CLOSED', 'CANCELLED'])

/** Относительный срок. Цвет SLA сюда не входит: его даёт только slaStatus. */
export function dueHint(
  due?: string | null,
  pausedAt?: string | null,
  status?: string | null,
): string {
  if (status && finished.has(status)) {
    return '—'
  }
  if (pausedAt) {
    return 'Пауза: ждём клиента'
  }
  if (!due) {
    return '—'
  }
  const minutes = dayjs(due).diff(dayjs(), 'minute')
  const abs = Math.abs(minutes)
  const hours = Math.round(abs / 60)
  const amount = hours >= 1 ? `${hours} ч` : `${abs} мин`
  return minutes >= 0 ? `через ${amount}` : `просрочено на ${amount}`
}

export function formatPaused(minutes?: number | null): string {
  const value = minutes ?? 0
  const hours = Math.floor(value / 60)
  const rest = value % 60
  return `${hours} ч ${rest} мин`
}

export function startOfMinskDay(value: dayjs.Dayjs): string {
  return dayjs.tz(value.format('YYYY-MM-DD'), MINSK).startOf('day').toISOString()
}

export function endOfMinskDay(value: dayjs.Dayjs): string {
  return dayjs.tz(value.format('YYYY-MM-DD'), MINSK).endOf('day').toISOString()
}
