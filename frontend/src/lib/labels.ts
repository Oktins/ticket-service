import type {
  AiSuggestionStatus,
  DayType,
  HistoryEventType,
  Priority,
  Role,
  Sentiment,
  SlaStatus,
  TicketChannel,
  TicketStatus,
} from '../api/types'

export const statusLabel: Record<TicketStatus, string> = {
  NEW: 'Новое',
  ASSIGNED: 'Назначено',
  IN_PROGRESS: 'В работе',
  WAITING_CUSTOMER: 'Ожидает клиента',
  RESOLVED: 'Решено',
  CLOSED: 'Закрыто',
  CANCELLED: 'Отменено',
}

export const priorityLabel: Record<Priority, string> = {
  LOW: 'Низкий',
  MEDIUM: 'Средний',
  HIGH: 'Высокий',
  CRITICAL: 'Критический',
}

export const slaLabel: Record<SlaStatus, string> = {
  ON_TRACK: 'В срок',
  AT_RISK: 'Под угрозой',
  BREACHED: 'Нарушен',
  MET: 'Выполнен',
}

export const slaColor: Record<SlaStatus, string> = {
  ON_TRACK: 'green',
  AT_RISK: 'orange',
  BREACHED: 'red',
  MET: 'blue',
}

export const roleLabel: Record<Role, string> = {
  CLIENT: 'Клиент',
  AGENT: 'Агент поддержки',
  SUPERVISOR: 'Руководитель',
  ADMIN: 'Администратор',
}

export const channelLabel: Record<TicketChannel, string> = {
  PORTAL: 'Портал',
  AI_ASSISTANT: 'ИИ-ассистент',
}

export const dayTypeLabel: Record<DayType, string> = {
  WORKING: 'Рабочий',
  NON_WORKING: 'Нерабочий',
  SHORTENED: 'Сокращённый',
}

export const calendarSourceLabel: Record<string, string> = {
  ISDAYOFF: 'isdayoff',
  DEFAULT: 'Правило по умолчанию',
  MANUAL: 'Задано вручную',
}

export const historyLabel: Record<HistoryEventType, string> = {
  CREATED: 'Создано',
  STATUS_CHANGED: 'Смена статуса',
  ASSIGNED: 'Назначен исполнитель',
  PRIORITY_CHANGED: 'Смена приоритета',
  CATEGORY_CHANGED: 'Смена категории',
  ESCALATED: 'Эскалация',
  SLA_WARNING: 'Предупреждение SLA',
  SLA_BREACHED: 'Нарушение SLA',
  AI_APPLIED: 'Применена подсказка ИИ',
  REOPENED: 'Возвращено в работу',
}

export const suggestionStatusLabel: Record<AiSuggestionStatus, string> = {
  APPLIED: 'Применено автоматически',
  PENDING: 'Ожидает решения',
  ACCEPTED: 'Принято',
  MODIFIED: 'Изменено',
  REJECTED: 'Отклонено',
  FAILED: 'Ошибка ИИ',
}

export const suggestionStatusColor: Record<AiSuggestionStatus, string> = {
  APPLIED: 'blue',
  PENDING: 'gold',
  ACCEPTED: 'green',
  MODIFIED: 'cyan',
  REJECTED: 'default',
  FAILED: 'red',
}

export const sentimentLabel: Record<Sentiment, string> = {
  POSITIVE: 'Позитивная',
  NEUTRAL: 'Нейтральная',
  NEGATIVE: 'Негативная',
}

export const sentimentColor: Record<Sentiment, string> = {
  POSITIVE: 'green',
  NEUTRAL: 'default',
  NEGATIVE: 'red',
}

export const statuses = Object.keys(statusLabel) as TicketStatus[]
export const priorities = Object.keys(priorityLabel) as Priority[]
export const slaStatuses = Object.keys(slaLabel) as SlaStatus[]
