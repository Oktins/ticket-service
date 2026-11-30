import { useQuery } from '@tanstack/react-query'
import { Select } from 'antd'

import { api } from '../../api/client'
import type { Group } from '../../api/types'

export function GroupFilter({
  value,
  onChange,
}: {
  value?: number
  onChange: (value?: number) => void
}) {
  const groups = useQuery({
    queryKey: ['support-groups'],
    queryFn: () => api<Group[]>('/support-groups'),
  })

  return (
    <Select<number>
      aria-label="Группа поддержки"
      placeholder="Все группы"
      allowClear
      value={value}
      loading={groups.isPending}
      onChange={onChange}
      options={(groups.data ?? []).flatMap(({ id, name }) =>
        id == null ? [] : [{ value: id, label: name }],
      )}
      style={{ minWidth: 216 }}
    />
  )
}
