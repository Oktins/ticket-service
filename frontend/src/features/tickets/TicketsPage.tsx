import { useQuery } from '@tanstack/react-query'
import { DatePicker, Input, Select, Table } from 'antd'
import type { TableProps } from 'antd'
import dayjs from 'dayjs'
import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router'

import { api } from '../../api/client'
import type { Category, Priority, TicketPage, TicketStatus, TicketSummary } from '../../api/types'
import { LoadState } from '../../components/LoadState'
import { StatusTag } from '../../components/StatusTag'
import { endOfMinskDay, formatDateTime, startOfMinskDay } from '../../lib/format'
import { priorities, priorityLabel, statuses, statusLabel } from '../../lib/labels'
import { isEmptyPage, readTicketQuery, ticketRequest } from './ticketQuery'

export function TicketsPage() {
  const [params, setParams] = useSearchParams()
  const navigate = useNavigate()
  const query = readTicketQuery(params, 'createdAt,desc')
  const [draft, setDraft] = useState(query.q)
  const [syncedQ, setSyncedQ] = useState(query.q)
  if (query.q !== syncedQ) {
    setSyncedQ(query.q)
    setDraft(query.q)
  }

  useEffect(() => {
    const current = params.get('q') ?? ''
    if (draft === current) {
      return
    }
    const timer = window.setTimeout(() => {
      setParams((prev) => {
        const next = new URLSearchParams(prev)
        if (draft) {
          next.set('q', draft)
        } else {
          next.delete('q')
        }
        next.delete('page')
        return next
      })
    }, 400)
    return () => window.clearTimeout(timer)
  }, [draft, params, setParams])

  const categories = useQuery({
    queryKey: ['categories'],
    queryFn: () => api<Category[]>('/categories'),
  })
  const tickets = useQuery({
    queryKey: ['tickets', query],
    queryFn: () => api<TicketPage>('/tickets', { query: ticketRequest(query) }),
  })

  function update(patch: Record<string, string | string[] | null>) {
    const next = new URLSearchParams(params)
    for (const [key, value] of Object.entries(patch)) {
      next.delete(key)
      if (value === null || value === '' || (Array.isArray(value) && value.length === 0)) {
        continue
      }
      if (Array.isArray(value)) {
        for (const item of value) {
          next.append(key, item)
        }
      } else {
        next.set(key, value)
      }
    }
    setParams(next)
  }

  const columns: TableProps<TicketSummary>['columns'] = [
    { title: 'Номер', dataIndex: 'number', sorter: true },
    { title: 'Тема', dataIndex: 'subject' },
    { title: 'Категория', dataIndex: 'categoryName', render: (value) => value || '—' },
    { title: 'Статус', dataIndex: 'status', render: (value: TicketStatus) => <StatusTag status={value} /> },
    {
      title: 'Приоритет',
      dataIndex: 'priority',
      sorter: true,
      render: (value: Priority) => (value ? priorityLabel[value] : '—'),
    },
    { title: 'Создано', dataIndex: 'createdAt', sorter: true, render: (value: string) => formatDateTime(value) },
    { title: 'Обновлено', dataIndex: 'updatedAt', sorter: true, render: (value: string) => formatDateTime(value) },
  ]

  return (
    <>
      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginBottom: 16 }}>
        <Select
          mode="multiple"
          allowClear
          placeholder="Статус"
          style={{ minWidth: 220 }}
          value={query.status}
          options={statuses.map((status) => ({ value: status, label: statusLabel[status] }))}
          onChange={(status) => update({ status, page: null })}
        />
        <Select
          allowClear
          placeholder="Приоритет"
          style={{ width: 160 }}
          value={query.priority}
          options={priorities.map((priority) => ({ value: priority, label: priorityLabel[priority] }))}
          onChange={(priority) => update({ priority: priority ?? null, page: null })}
        />
        <Select
          allowClear
          placeholder="Категория"
          style={{ width: 220 }}
          value={query.categoryId}
          options={(categories.data ?? []).map((category) => ({
            value: String(category.id),
            label: category.name,
          }))}
          onChange={(categoryId) => update({ categoryId: categoryId ?? null, page: null })}
        />
        <DatePicker.RangePicker
          value={
            query.createdFrom && query.createdTo
              ? [dayjs(query.createdFrom), dayjs(query.createdTo)]
              : null
          }
          onChange={(range) =>
            update({
              createdFrom: range?.[0] ? startOfMinskDay(range[0]) : null,
              createdTo: range?.[1] ? endOfMinskDay(range[1]) : null,
              page: null,
            })
          }
        />
        <Input.Search
          allowClear
          placeholder="Поиск"
          style={{ width: 240 }}
          value={draft}
          onChange={(event) => setDraft(event.target.value)}
        />
      </div>
      <LoadState
        isLoading={tickets.isLoading}
        isError={tickets.isError}
        isEmpty={isEmptyPage(tickets.data)}
        emptyText="Обращений пока нет. Создайте первое."
        onRetry={() => void tickets.refetch()}
      >
        <Table
          rowKey="id"
          columns={columns}
          dataSource={tickets.data?.content ?? []}
          onRow={(record) => ({ onClick: () => navigate(`/tickets/${record.id}`), style: { cursor: 'pointer' } })}
          pagination={{
            current: (tickets.data?.page ?? 0) + 1,
            pageSize: tickets.data?.size ?? query.size,
            total: tickets.data?.totalElements ?? 0,
            showSizeChanger: true,
          }}
          onChange={(pagination, filters, sorter) => {
            void filters
            const one = Array.isArray(sorter) ? sorter[0] : sorter
            const field = typeof one?.field === 'string' ? one.field : undefined
            const sort = field && one?.order ? `${field},${one.order === 'ascend' ? 'asc' : 'desc'}` : null
            update({
              page: pagination.current ? String(pagination.current - 1) : '0',
              size: pagination.pageSize ? String(pagination.pageSize) : null,
              sort,
            })
          }}
        />
      </LoadState>
    </>
  )
}
