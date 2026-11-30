import type { Priority, TicketStatus } from '../../api/types'

export const reportTitle = {
  R1: 'Соблюдение SLA',
  R2: 'Эффективность агентов',
  R3: 'Категории и динамика',
  R4: 'Эффективность ИИ',
}
export type ReportCode = keyof typeof reportTitle
export type ColumnType = 'STRING' | 'INT' | 'DECIMAL' | 'PERCENT' | 'HOURS'
export type ReportRow = Record<string, string | number | boolean | null>

export type Report = {
  code: ReportCode
  title: string
  from: string
  to: string
  groupId?: number
  columns: Array<{ key: string; title: string; type: ColumnType }>
  rows: ReportRow[]
  totals?: ReportRow
  series: Array<{ date: string; created: number; resolved: number }>
}

export type DueTicket = {
  id: number
  number: string
  subject: string
  priority: Priority
  status: TicketStatus
  groupName?: string
  assigneeName?: string
  resolutionDueAt?: string
  overdueMinutes: number
}

export type Dashboard = {
  generatedAt: string
  counters: {
    active: number
    onTrack: number
    atRisk: number
    breached: number
    waitingCustomer: number
    unassigned: number
  }
  atRisk: DueTicket[]
  breached: DueTicket[]
  agentLoad: Array<{
    agentId: number
    fullName: string
    active: number
    limit: number
    groups: string[]
  }>
  byPriority: Array<{ priority: Priority; active: number; breached: number }>
}
