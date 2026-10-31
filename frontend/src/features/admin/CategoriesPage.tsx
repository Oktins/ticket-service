import { useMutation, useQuery } from '@tanstack/react-query'
import { Button, Form, Input, InputNumber, Modal, Select, Space, Switch, Table } from 'antd'
import { useState } from 'react'

import { api } from '../../api/client'
import type { Category, Group, Keyword } from '../../api/types'
import { queryClient } from '../../app/queryClient'
import { LoadState } from '../../components/LoadState'

type Draft = {
  code: string
  name: string
  description: string
  defaultGroupId?: number
  active: boolean
}

export function CategoriesPage() {
  const [editing, setEditing] = useState<Category | 'new' | null>(null)
  const [keywordsOf, setKeywordsOf] = useState<Category | null>(null)
  const categories = useQuery({
    queryKey: ['admin-categories'],
    queryFn: () => api<Category[]>('/admin/categories'),
  })
  const groups = useQuery({
    queryKey: ['admin-groups'],
    queryFn: () => api<Group[]>('/admin/support-groups'),
  })
  const save = useMutation({
    mutationFn: (value: { id?: number; body: Draft }) =>
      value.id
        ? api(`/admin/categories/${value.id}`, { method: 'PUT', body: value.body })
        : api('/admin/categories', { method: 'POST', body: value.body }),
    onSuccess: async () => {
      setEditing(null)
      await queryClient.invalidateQueries({ queryKey: ['admin-categories'] })
    },
  })

  return (
    <>
      <Button type="primary" style={{ marginBottom: 16 }} onClick={() => setEditing('new')}>
        Новая категория
      </Button>
      <LoadState
        isLoading={categories.isLoading}
        isError={categories.isError}
        isEmpty={(categories.data?.length ?? 0) === 0}
        emptyText="Категорий нет"
        onRetry={() => void categories.refetch()}
      >
        <Table
          rowKey="id"
          dataSource={categories.data ?? []}
          columns={[
            { title: 'Код', dataIndex: 'code' },
            { title: 'Название', dataIndex: 'name' },
            { title: 'Группа', dataIndex: 'defaultGroupName' },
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
                  <Button size="small" onClick={() => setKeywordsOf(item)}>
                    Ключевые слова
                  </Button>
                </Space>
              ),
            },
          ]}
        />
      </LoadState>
      <Modal
        open={editing !== null}
        onCancel={() => setEditing(null)}
        footer={null}
        destroyOnHidden
        title="Категория"
      >
        {editing ? (
          <CategoryEditor
            groups={groups.data ?? []}
            initial={editing === 'new' ? undefined : editing}
            onSubmit={(body) =>
              save.mutate({ id: editing === 'new' ? undefined : editing.id, body })
            }
          />
        ) : null}
      </Modal>
      <Modal
        open={keywordsOf !== null}
        onCancel={() => setKeywordsOf(null)}
        footer={null}
        destroyOnHidden
        title="Ключевые слова"
      >
        {keywordsOf ? <Keywords category={keywordsOf} onDone={() => setKeywordsOf(null)} /> : null}
      </Modal>
    </>
  )
}

function CategoryEditor({
  initial,
  groups,
  onSubmit,
}: {
  initial?: Category
  groups: Group[]
  onSubmit: (body: Draft) => void
}) {
  const [code, setCode] = useState(initial?.code ?? '')
  const [name, setName] = useState(initial?.name ?? '')
  const [description, setDescription] = useState(initial?.description ?? '')
  const [defaultGroupId, setGroup] = useState<number | undefined>(initial?.defaultGroupId)
  const [active, setActive] = useState(initial?.active ?? true)
  return (
    <Form
      layout="vertical"
      onFinish={() => {
        if (!defaultGroupId) return
        onSubmit({ code: code.trim(), name: name.trim(), description, defaultGroupId, active })
      }}
    >
      <Form.Item label="Код" required>
        <Input value={code} onChange={(event) => setCode(event.target.value)} />
      </Form.Item>
      <Form.Item label="Название" required>
        <Input value={name} onChange={(event) => setName(event.target.value)} />
      </Form.Item>
      <Form.Item label="Описание">
        <Input.TextArea
          value={description}
          onChange={(event) => setDescription(event.target.value)}
        />
      </Form.Item>
      <Form.Item label="Группа по умолчанию" required>
        <Select
          value={defaultGroupId}
          options={groups.map((group) => ({ value: group.id, label: group.name }))}
          onChange={setGroup}
        />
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

function Keywords({ category, onDone }: { category: Category; onDone: () => void }) {
  const query = useQuery({
    queryKey: ['keywords', category.id],
    queryFn: () => api<Keyword[]>(`/admin/categories/${category.id}/keywords`),
  })
  const [rows, setRows] = useState<{ keyword: string; weight: number }[] | null>(null)
  const list =
    rows ??
    (query.data ?? []).map((item) => ({ keyword: item.keyword ?? '', weight: item.weight ?? 1 }))
  const save = useMutation({
    mutationFn: () =>
      api(`/admin/categories/${category.id}/keywords`, {
        method: 'PUT',
        body: { keywords: list.filter((row) => row.keyword.trim()) },
      }),
    onSuccess: onDone,
  })
  return (
    <Form layout="vertical" onFinish={() => save.mutate()}>
      {list.map((row, index) => (
        <Space key={index} style={{ display: 'flex', marginBottom: 8 }}>
          <Input
            placeholder="Слово"
            value={row.keyword}
            onChange={(event) =>
              setRows(
                list.map((item, itemIndex) =>
                  itemIndex === index ? { ...item, keyword: event.target.value } : item,
                ),
              )
            }
          />
          <InputNumber
            min={1}
            max={5}
            value={row.weight}
            onChange={(weight) =>
              setRows(
                list.map((item, itemIndex) =>
                  itemIndex === index ? { ...item, weight: weight ?? 1 } : item,
                ),
              )
            }
          />
        </Space>
      ))}
      <Button
        onClick={() => setRows([...list, { keyword: '', weight: 1 }])}
        style={{ marginRight: 8 }}
      >
        Добавить слово
      </Button>
      <Button type="primary" htmlType="submit" loading={save.isPending}>
        Сохранить
      </Button>
    </Form>
  )
}
