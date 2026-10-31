import type { Priority, SlaStatus, TicketPage, TicketStatus } from '../../api/types'

export type TicketQuery = {
  page: number
  size: number
  sort: string
  status: TicketStatus[]
  priority?: Priority
  categoryId?: string
  q: string
  createdFrom?: string
  createdTo?: string
  scope?: string
  groupId?: string
  assigneeId?: string
  slaStatus?: SlaStatus
}

export function readTicketQuery(
  params: URLSearchParams,
  fallbackSort: string,
  fallbackScope?: string,
): TicketQuery {
  return {
    page: numberOr(params.get('page'), 0),
    size: numberOr(params.get('size'), 20),
    sort: params.get('sort') || fallbackSort,
    status: params.getAll('status') as TicketStatus[],
    priority: (params.get('priority') as Priority | null) || undefined,
    categoryId: params.get('categoryId') || undefined,
    q: params.get('q') ?? '',
    createdFrom: params.get('createdFrom') || undefined,
    createdTo: params.get('createdTo') || undefined,
    scope: params.get('scope') || fallbackScope,
    groupId: params.get('groupId') || undefined,
    assigneeId: params.get('assigneeId') || undefined,
    slaStatus: (params.get('slaStatus') as SlaStatus | null) || undefined,
  }
}

export function ticketRequest(query: TicketQuery) {
  return {
    page: query.page,
    size: query.size,
    sort: query.sort,
    status: query.status,
    priority: query.priority,
    categoryId: query.categoryId,
    q: query.q || undefined,
    createdFrom: query.createdFrom,
    createdTo: query.createdTo,
    scope: query.scope,
    groupId: query.groupId,
    assigneeId: query.assigneeId,
    slaStatus: query.slaStatus,
  }
}

export function isEmptyPage(page?: TicketPage) {
  return (page?.content?.length ?? 0) === 0
}

export function columnSort(sort: string, field: string): 'ascend' | 'descend' | undefined {
  const [name, direction] = sort.split(',')
  if (name !== field) {
    return undefined
  }
  return direction === 'asc' ? 'ascend' : 'descend'
}

export function sortParam(
  field: unknown,
  order: 'ascend' | 'descend' | null | undefined,
  fallback: string,
): string | null {
  if (typeof field !== 'string' || !order) {
    return null
  }
  const value = `${field},${order === 'ascend' ? 'asc' : 'desc'}`
  return value === fallback ? null : value
}

function numberOr(value: string | null, fallback: number) {
  if (value == null || value.trim() === '') {
    return fallback
  }
  const parsed = Number(value)
  return Number.isFinite(parsed) ? parsed : fallback
}
