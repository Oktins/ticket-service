import { Tag } from 'antd'

import type { SlaStatus } from '../api/types'
import { slaColor, slaLabel } from '../lib/labels'

export function SlaBadge({
  status,
  paused,
}: {
  status?: SlaStatus | null
  paused?: boolean
}) {
  if (paused) {
    return <Tag color="gold">Пауза</Tag>
  }
  if (!status) {
    return null
  }
  return <Tag color={slaColor[status]}>{slaLabel[status]}</Tag>
}
