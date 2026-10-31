import { useMutation, useQuery } from '@tanstack/react-query'
import { Button, Input, InputNumber, Switch, Table } from 'antd'
import { useState } from 'react'

import { api } from '../../api/client'
import type { Setting } from '../../api/types'
import { queryClient } from '../../app/queryClient'
import { LoadState } from '../../components/LoadState'

export function SettingsPage() {
  const settings = useQuery({
    queryKey: ['settings'],
    queryFn: () => api<Setting[]>('/admin/settings'),
  })
  return (
    <LoadState
      isLoading={settings.isLoading}
      isError={settings.isError}
      isEmpty={(settings.data?.length ?? 0) === 0}
      emptyText="Настроек нет"
      onRetry={() => void settings.refetch()}
    >
      <Table
        rowKey="key"
        pagination={false}
        dataSource={settings.data ?? []}
        columns={[
          { title: 'Ключ', dataIndex: 'key' },
          { title: 'Описание', dataIndex: 'description' },
          { title: 'Значение', render: (_, setting) => <SettingField setting={setting} /> },
        ]}
      />
    </LoadState>
  )
}

function SettingField({ setting }: { setting: Setting }) {
  const [value, setValue] = useState(setting.value ?? '')
  const save = useMutation({
    mutationFn: () => api(`/admin/settings/${setting.key}`, { method: 'PUT', body: { value } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['settings'] }),
  })
  return (
    <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
      {setting.valueType === 'BOOLEAN' ? (
        <Switch
          checked={value === 'true'}
          onChange={(checked) => setValue(checked ? 'true' : 'false')}
        />
      ) : setting.valueType === 'INTEGER' || setting.valueType === 'DECIMAL' ? (
        <InputNumber
          value={value === '' ? null : Number(value)}
          step={setting.valueType === 'DECIMAL' ? 0.1 : 1}
          onChange={(next) => setValue(next === null ? '' : String(next))}
        />
      ) : (
        <Input value={value} onChange={(event) => setValue(event.target.value)} />
      )}
      <Button size="small" type="primary" loading={save.isPending} onClick={() => save.mutate()}>
        Сохранить
      </Button>
    </div>
  )
}
