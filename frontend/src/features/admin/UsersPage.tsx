import { useMutation, useQuery } from '@tanstack/react-query'
import { Button, Form, Input, Modal, Popconfirm, Select, Space, Table } from 'antd'
import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'

import { api } from '../../api/client'
import { useSession } from '../../api/session'
import type { UserAdmin, UserPage } from '../../api/types'
import { queryClient } from '../../app/queryClient'
import { LoadState } from '../../components/LoadState'
import { applyApiErrors, applyZodError } from '../../lib/formErrors'
import { roleLabel } from '../../lib/labels'
import { employeeSchema, type EmployeeValues } from '../../lib/schemas'
import { Controller, useForm } from 'react-hook-form'

export function UsersPage() {
  const me = useSession((state) => state.user)
  const [params, setParams] = useSearchParams()
  const q = params.get('q') ?? ''
  const page = Number(params.get('page') ?? '0')
  const [draft, setDraft] = useState(q)
  const [syncedQ, setSyncedQ] = useState(q)
  if (q !== syncedQ) {
    setSyncedQ(q)
    setDraft(q)
  }
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<UserAdmin | null>(null)
  const form = useForm<EmployeeValues>({
    defaultValues: { fullName: '', email: '', password: '', role: 'AGENT' },
  })
  const [role, setRole] = useState<EmployeeValues['role']>('AGENT')

  useEffect(() => {
    if (draft === (params.get('q') ?? '')) return
    const timer = window.setTimeout(() => {
      setParams((prev) => {
        const next = new URLSearchParams(prev)
        if (draft) next.set('q', draft)
        else next.delete('q')
        next.delete('page')
        return next
      })
    }, 400)
    return () => window.clearTimeout(timer)
  }, [draft, params, setParams])

  const users = useQuery({
    queryKey: ['admin-users', q, page],
    queryFn: () => api<UserPage>('/admin/users', { query: { q, page, size: 20 } }),
  })
  const create = useMutation({
    mutationFn: (body: EmployeeValues) => api('/admin/users', { method: 'POST', body }),
    onSuccess: async () => {
      setOpen(false)
      form.reset()
      await queryClient.invalidateQueries({ queryKey: ['admin-users'] })
    },
  })
  const update = useMutation({
    mutationFn: (user: UserAdmin & { fullName: string; role: 'AGENT' | 'SUPERVISOR' | 'ADMIN' }) =>
      api(`/admin/users/${user.id}`, {
        method: 'PATCH',
        body: { fullName: user.fullName, role: user.role },
      }),
    onSuccess: async () => {
      setEditing(null)
      await queryClient.invalidateQueries({ queryKey: ['admin-users'] })
    },
  })
  const block = useMutation({
    mutationFn: (user: UserAdmin) =>
      api(`/admin/users/${user.id}/${user.status === 'BLOCKED' ? 'unblock' : 'block'}`, {
        method: 'POST',
      }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['admin-users'] }),
  })

  return (
    <>
      <Space style={{ marginBottom: 16 }}>
        <Input.Search
          value={draft}
          onChange={(event) => setDraft(event.target.value)}
          placeholder="Поиск"
        />
        <Button type="primary" onClick={() => setOpen(true)}>
          Создать сотрудника
        </Button>
      </Space>
      <LoadState
        isLoading={users.isLoading}
        isError={users.isError}
        isEmpty={(users.data?.content?.length ?? 0) === 0}
        emptyText="Пользователи не найдены"
        onRetry={() => void users.refetch()}
      >
        <Table
          rowKey="id"
          dataSource={users.data?.content ?? []}
          pagination={{
            current: page + 1,
            total: users.data?.totalElements ?? 0,
            pageSize: 20,
            onChange: (next) =>
              setParams((prev) => {
                const value = new URLSearchParams(prev)
                value.set('page', String(next - 1))
                return value
              }),
          }}
          columns={[
            { title: 'ФИО', dataIndex: 'fullName' },
            { title: 'E-mail', dataIndex: 'email' },
            {
              title: 'Роль',
              dataIndex: 'role',
              render: (role) => (role ? roleLabel[role as keyof typeof roleLabel] : '—'),
            },
            { title: 'Статус', dataIndex: 'status' },
            {
              title: '',
              render: (_, user) => (
                <Space>
                  {user.role !== 'CLIENT' ? (
                    <Button size="small" onClick={() => setEditing(user)}>
                      Изменить
                    </Button>
                  ) : null}
                  {user.id !== me?.id ? (
                    <Popconfirm
                      title={
                        user.status === 'BLOCKED'
                          ? 'Разблокировать пользователя?'
                          : 'Заблокировать пользователя?'
                      }
                      onConfirm={() => block.mutate(user)}
                    >
                      <Button size="small" danger={user.status !== 'BLOCKED'}>
                        {user.status === 'BLOCKED' ? 'Разблокировать' : 'Заблокировать'}
                      </Button>
                    </Popconfirm>
                  ) : null}
                </Space>
              ),
            },
          ]}
        />
      </LoadState>
      <Modal
        title="Новый сотрудник"
        open={open}
        onCancel={() => setOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Form
          layout="vertical"
          onFinish={form.handleSubmit(async (values) => {
            const parsed = employeeSchema.safeParse(values)
            if (!parsed.success) {
              applyZodError(parsed.error, form.setError)
              return
            }
            try {
              await create.mutateAsync(parsed.data)
            } catch (error) {
              applyApiErrors(error, form.setError)
            }
          })}
        >
          <Form.Item label="ФИО" help={form.formState.errors.fullName?.message}>
            <Controller
              name="fullName"
              control={form.control}
              render={({ field }) => <Input aria-label="ФИО" {...field} />}
            />
          </Form.Item>
          <Form.Item label="E-mail" help={form.formState.errors.email?.message}>
            <Controller
              name="email"
              control={form.control}
              render={({ field }) => <Input aria-label="E-mail" {...field} />}
            />
          </Form.Item>
          <Form.Item label="Пароль" help={form.formState.errors.password?.message}>
            <Controller
              name="password"
              control={form.control}
              render={({ field }) => <Input.Password aria-label="Пароль" {...field} />}
            />
          </Form.Item>
          <Form.Item label="Роль">
            <Select
              aria-label="Роль"
              value={role}
              options={[
                { value: 'AGENT', label: roleLabel.AGENT },
                { value: 'SUPERVISOR', label: roleLabel.SUPERVISOR },
                { value: 'ADMIN', label: roleLabel.ADMIN },
              ]}
              onChange={(next: EmployeeValues['role']) => {
                setRole(next)
                form.setValue('role', next)
              }}
            />
          </Form.Item>
          <Button type="primary" htmlType="submit" loading={create.isPending}>
            Создать
          </Button>
        </Form>
      </Modal>
      <Modal
        title="Сотрудник"
        open={editing !== null}
        onCancel={() => setEditing(null)}
        footer={null}
        destroyOnHidden
      >
        {editing ? (
          <EditEmployee
            user={editing}
            onSave={(fullName, role) => update.mutate({ ...editing, fullName, role })}
          />
        ) : null}
      </Modal>
    </>
  )
}

function EditEmployee({
  user,
  onSave,
}: {
  user: UserAdmin
  onSave: (fullName: string, role: 'AGENT' | 'SUPERVISOR' | 'ADMIN') => void
}) {
  const [fullName, setFullName] = useState(user.fullName ?? '')
  const [role, setRole] = useState<'AGENT' | 'SUPERVISOR' | 'ADMIN'>(
    user.role === 'SUPERVISOR' || user.role === 'ADMIN' ? user.role : 'AGENT',
  )
  return (
    <Form
      layout="vertical"
      onFinish={() => {
        if (fullName.trim().length < 2) return
        onSave(fullName.trim(), role)
      }}
    >
      <Form.Item label="ФИО">
        <Input value={fullName} onChange={(event) => setFullName(event.target.value)} />
      </Form.Item>
      <Form.Item label="Роль">
        <Select
          value={role}
          options={[
            { value: 'AGENT', label: roleLabel.AGENT },
            { value: 'SUPERVISOR', label: roleLabel.SUPERVISOR },
            { value: 'ADMIN', label: roleLabel.ADMIN },
          ]}
          onChange={setRole}
        />
      </Form.Item>
      <Button type="primary" htmlType="submit">
        Сохранить
      </Button>
    </Form>
  )
}
