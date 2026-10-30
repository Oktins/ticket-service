import { Tag } from 'antd'

import type { TicketStatus } from '../api/types'
import { statusLabel } from '../lib/labels'

const color: Record<TicketStatus, string> = {
  NEW: 'blue',
  ASSIGNED: 'cyan',
  IN_PROGRESS: 'processing',
  WAITING_CUSTOMER: 'gold',
  RESOLVED: 'green',
  CLOSED: 'default',
  CANCELLED: 'red',
}

export function StatusTag({ status }: { status?: TicketStatus | null }) {
  if (!status) {
    return null
  }
  return <Tag color={color[status]}>{statusLabel[status]}</Tag>
}
