import { useMutation, useQuery } from '@tanstack/react-query'
import { Button, Drawer, Form, Input, Modal, Select, Space, Switch, Table } from 'antd'
import { useState } from 'react'

import { api } from '../../api/client'
import type { Group, Member, UserPage } from '../../api/types'
import { queryClient } from '../../app/queryClient'
import { LoadState } from '../../components/LoadState'
import { roleLabel } from '../../lib/labels'

type GroupForm = { name: string; description: string; telegramChatId: string; active: boolean }

export function GroupsPage() {
  const [editing, setEditing] = useState<Group | 'new' | null>(null)
  const [group, setGroup] = useState<Group | null>(null)
  const groups = useQuery({
    queryKey: ['admin-groups'],
    queryFn: () => api<Group[]>('/admin/support-groups'),
  })
  const save = useMutation({
    mutationFn: (value: { id?: number; body: GroupForm }) =>
      value.id
        ? api(`/admin/support-groups/${value.id}`, { method: 'PUT', body: value.body })
        : api('/admin/support-groups', { method: 'POST', body: value.body }),
    onSuccess: async () => {
      setEditing(null)
      await queryClient.invalidateQueries({ queryKey: ['admin-groups'] })
    },
  })

  return (
    <>
      <Button type="primary" style={{ marginBottom: 16 }} onClick={() => setEditing('new')}>
        Новая группа
      </Button>
      <LoadState
        isLoading={groups.isLoading}
        isError={groups.isError}
        isEmpty={(groups.data?.length ?? 0) === 0}
        emptyText="Групп пока нет"
        onRetry={() => void groups.refetch()}
      >
        <Table
          rowKey="id"
          dataSource={groups.data ?? []}
          columns={[
            { title: 'Название', dataIndex: 'name' },
            { title: 'Описание', dataIndex: 'description' },
            { title: 'Telegram', dataIndex: 'telegramChatId' },
            {
              title: 'Активна',
              dataIndex: 'active',
              render: (active: boolean) => (active ? 'Да' : 'Нет'),
            },
            {
              title: '',
              render: (_, item) => (
                <Space>
                  <Button size="small" onClick={() => setEditing(item)}>
                    Изменить
                  </Button>
                  <Button size="small" onClick={() => setGroup(item)}>
                    Состав
                  </Button>
                </Space>
              ),
            },
          ]}
        />
      </LoadState>
      <Modal
        title={editing === 'new' ? 'Новая группа' : 'Группа'}
        open={editing !== null}
        onCancel={() => setEditing(null)}
        footer={null}
        destroyOnHidden
      >
        {editing ? (
          <GroupEditor
            initial={editing === 'new' ? undefined : editing}
            onSubmit={(body) =>
              save.mutate({ id: editing === 'new' ? undefined : editing.id, body })
            }
          />
        ) : null}
      </Modal>
      <Drawer title={group?.name} open={group !== null} onClose={() => setGroup(null)} size="large">
        {group ? <Members group={group} /> : null}
      </Drawer>
    </>
  )
}

function GroupEditor({
  initial,
  onSubmit,
}: {
  initial?: Group
  onSubmit: (body: GroupForm) => void
}) {
  const [name, setName] = useState(initial?.name ?? '')
  const [description, setDescription] = useState(initial?.description ?? '')
  const [telegramChatId, setTelegram] = useState(initial?.telegramChatId ?? '')
  const [active, setActive] = useState(initial?.active ?? true)
  return (
    <Form
      layout="vertical"
      onFinish={() => onSubmit({ name: name.trim(), description, telegramChatId, active })}
    >
      <Form.Item label="Название" required>
        <Input value={name} onChange={(event) => setName(event.target.value)} />
      </Form.Item>
      <Form.Item label="Описание">
        <Input.TextArea
          value={description}
          onChange={(event) => setDescription(event.target.value)}
        />
      </Form.Item>
      <Form.Item label="Telegram chat id">
        <Input value={telegramChatId} onChange={(event) => setTelegram(event.target.value)} />
      </Form.Item>
      <Form.Item label="Активна">
        <Switch checked={active} onChange={setActive} />
      </Form.Item>
      <Button type="primary" htmlType="submit">
        Сохранить
      </Button>
    </Form>
  )
}

function Members({ group }: { group: Group }) {
  const [userId, setUserId] = useState<number | null>(null)
  const members = useQuery({
    queryKey: ['group-members', group.id],
    queryFn: () => api<Member[]>(`/admin/support-groups/${group.id}/members`),
  })
  const staff = useQuery({
    queryKey: ['staff-options'],
    queryFn: () => api<UserPage>('/admin/users', { query: { status: 'ACTIVE', size: 100 } }),
  })
  const add = useMutation({
    mutationFn: () => api(`/admin/support-groups/${group.id}/members/${userId}`, { method: 'PUT' }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['group-members', group.id] }),
  })
  const remove = useMutation({
    mutationFn: (id: number) =>
      api(`/admin/support-groups/${group.id}/members/${id}`, { method: 'DELETE' }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['group-members', group.id] }),
  })
  const options = (staff.data?.content ?? []).filter(
    (user) => user.role === 'AGENT' || user.role === 'SUPERVISOR',
  )
  return (
    <>
      <Space style={{ marginBottom: 16 }}>
        <Select
          style={{ width: 280 }}
          placeholder="Агент или руководитель"
          value={userId ?? undefined}
          options={options.map((user) => ({
            value: user.id,
            label: `${user.fullName} (${user.role ? roleLabel[user.role] : ''})`,
          }))}
          onChange={setUserId}
        />
        <Button type="primary" disabled={userId === null} onClick={() => add.mutate()}>
          Добавить
        </Button>
      </Space>
      <LoadState
        isLoading={members.isLoading}
        isError={members.isError}
        isEmpty={(members.data?.length ?? 0) === 0}
        emptyText="В группе никого нет"
        onRetry={() => void members.refetch()}
      >
        <Table
          rowKey="userId"
          dataSource={members.data ?? []}
          pagination={false}
          columns={[
            { title: 'ФИО', dataIndex: 'fullName' },
            {
              title: 'Роль',
              dataIndex: 'role',
              render: (role: Member['role']) => (role ? roleLabel[role] : '—'),
            },
            {
              title: '',
              render: (_, member) => (
                <Button
                  size="small"
                  danger
                  onClick={() => member.userId && remove.mutate(member.userId)}
                >
                  Удалить
                </Button>
              ),
            },
          ]}
        />
      </LoadState>
    </>
  )
}
