import type { Role, TicketStatus, TransitionAction } from '../api/types'

export type ExtraAction = 'CLASSIFY' | 'REASSIGN' | 'COMMENT' | 'RATE'
export type Action = TransitionAction | ExtraAction

export type Actor = {
  id?: number
  role?: Role
  groupIds: number[]
}

export type TicketFacts = {
  status?: TicketStatus
  clientId?: number
  assigneeId?: number
  groupId?: number
  hasFeedback?: boolean
}

const openForAssign: TicketStatus[] = ['NEW', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_CUSTOMER']
const nonFinal: TicketStatus[] = ['NEW', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_CUSTOMER']

/**
 * Видимость кнопок карточки. Окончательное решение принимает backend.
 */
export function availableActions(actor: Actor, ticket: TicketFacts): Action[] {
  const role = actor.role
  const status = ticket.status
  if (!role || !status || role === 'ADMIN') {
    return []
  }
  const assignee = actor.id != null && actor.id === ticket.assigneeId
  const author = role === 'CLIENT' && actor.id != null && actor.id === ticket.clientId
  const member = ticket.groupId != null && actor.groupIds.includes(ticket.groupId)
  const actions: Action[] = []

  if (role === 'AGENT' && status === 'NEW' && member) {
    actions.push('TAKE')
  }
  if (assignee && status === 'ASSIGNED') {
    actions.push('START')
  }
  if (assignee && status === 'IN_PROGRESS') {
    actions.push('WAIT_CUSTOMER', 'RESOLVE')
  }
  if (assignee && status === 'WAITING_CUSTOMER') {
    actions.push('RESUME')
  }
  if (
    (role === 'SUPERVISOR' || (role === 'AGENT' && assignee)) &&
    (status === 'NEW' || status === 'ASSIGNED' || status === 'IN_PROGRESS')
  ) {
    actions.push('ESCALATE')
  }
  if (role === 'SUPERVISOR' && openForAssign.includes(status)) {
    actions.push('REASSIGN')
  }
  if (author && status === 'RESOLVED') {
    actions.push('CLOSE', 'REOPEN')
  }
  if (author && (status === 'NEW' || status === 'ASSIGNED')) {
    actions.push('CANCEL')
  }
  if ((role === 'AGENT' || role === 'SUPERVISOR') && nonFinal.includes(status)) {
    actions.push('CLASSIFY')
  }
  if (
    (author || role === 'AGENT' || role === 'SUPERVISOR') &&
    status !== 'CLOSED' &&
    status !== 'CANCELLED'
  ) {
    actions.push('COMMENT')
  }
  if (author && (status === 'RESOLVED' || status === 'CLOSED') && !ticket.hasFeedback) {
    actions.push('RATE')
  }
  return actions
}
