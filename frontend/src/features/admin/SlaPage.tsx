import { useMutation, useQuery } from '@tanstack/react-query'
import { Button, Form, InputNumber, Switch, Table, Typography } from 'antd'
import { useState } from 'react'

import { api } from '../../api/client'
import type { SlaPolicy } from '../../api/types'
import { queryClient } from '../../app/queryClient'
import { LoadState } from '../../components/LoadState'
import { priorityLabel } from '../../lib/labels'

export function SlaPage() {
  const policies = useQuery({
    queryKey: ['sla'],
    queryFn: () => api<SlaPolicy[]>('/admin/sla-policies'),
  })
  return (
    <LoadState
      isLoading={policies.isLoading}
      isError={policies.isError}
      isEmpty={(policies.data?.length ?? 0) === 0}
      emptyText="Политики SLA не найдены"
      onRetry={() => void policies.refetch()}
    >
      <Table
        rowKey="id"
        pagination={false}
        dataSource={policies.data ?? []}
        columns={[
          {
            title: 'Приоритет',
            dataIndex: 'priority',
            render: (_priority: SlaPolicy['priority'], policy) =>
              policy.priority ? priorityLabel[policy.priority] : policy.name,
          },
          {
            title: 'Сроки',
            render: (_, policy) => <PolicyEditor policy={policy} />,
          },
        ]}
      />
    </LoadState>
  )
}

function PolicyEditor({ policy }: { policy: SlaPolicy }) {
  const [first, setFirst] = useState(policy.firstResponseMinutes ?? 1)
  const [resolution, setResolution] = useState(policy.resolutionMinutes ?? 1)
  const [active, setActive] = useState(policy.active ?? true)
  const save = useMutation({
    mutationFn: () =>
      api(`/admin/sla-policies/${policy.id}`, {
        method: 'PUT',
        body: {
          name: policy.name,
          firstResponseMinutes: first,
          resolutionMinutes: resolution,
          active,
        },
      }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['sla'] }),
  })
  const invalid = resolution <= first
  return (
    <Form layout="inline" onFinish={() => save.mutate()}>
      <Form.Item label="Первый ответ, мин" help={hours(first)}>
        <InputNumber min={1} value={first} onChange={(value) => setFirst(value ?? 1)} />
      </Form.Item>
      <Form.Item
        label="Решение, мин"
        validateStatus={invalid ? 'error' : ''}
        help={invalid ? 'Решение должно быть больше первого ответа' : hours(resolution)}
      >
        <InputNumber min={1} value={resolution} onChange={(value) => setResolution(value ?? 1)} />
      </Form.Item>
      <Form.Item label="Активна">
        <Switch checked={active} onChange={setActive} />
      </Form.Item>
      <Button type="primary" htmlType="submit" disabled={invalid} loading={save.isPending}>
        Сохранить
      </Button>
      <Typography.Text type="secondary" />
    </Form>
  )
}

function hours(minutes: number) {
  const value = Math.round((minutes / 60) * 10) / 10
  return `${value} ч`
}
