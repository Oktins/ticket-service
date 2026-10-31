import { useMutation, useQuery } from '@tanstack/react-query'
import { Button, Input, Select, Table, Tabs } from 'antd'
import type { TableProps } from 'antd'
import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router'

import { api } from '../../api/client'
import { useSession } from '../../api/session'
import type {
  Category,
  Group,
  Member,
  Priority,
  SlaStatus,
  TicketPage,
  TicketStatus,
  TicketSummary,
} from '../../api/types'
import { queryClient } from '../../app/queryClient'
import { LoadState } from '../../components/LoadState'
import { SlaBadge } from '../../components/SlaBadge'
import { StatusTag } from '../../components/StatusTag'
import { dueHint, formatDateTime } from '../../lib/format'
import {
  priorities,
  priorityLabel,
  slaLabel,
  slaStatuses,
  statuses,
  statusLabel,
} from '../../lib/labels'
import { columnSort, isEmptyPage, readTicketQuery, sortParam, ticketRequest } from './ticketQuery'

const border: Record<string, string> = {
  ON_TRACK: '#52c41a',
  AT_RISK: '#fa8c16',
  BREACHED: '#f5222d',
  MET: '#1677ff',
}

export function QueuePage() {
  const role = useSession((state) => state.user?.role)
  const [params, setParams] = useSearchParams()
  const navigate = useNavigate()
  const fallbackScope = role === 'AGENT' ? 'mine' : 'all'
  const query = readTicketQuery(params, 'resolutionDueAt,asc', fallbackScope)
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
        if (draft) next.set('q', draft)
        else next.delete('q')
        next.delete('page')
        return next
      })
    }, 400)
    return () => window.clearTimeout(timer)
  }, [draft, params, setParams])

  const tickets = useQuery({
    queryKey: ['tickets', query],
    queryFn: () => api<TicketPage>('/tickets', { query: ticketRequest(query) }),
    refetchInterval: () => (document.visibilityState === 'visible' ? 30_000 : false),
  })
  const categories = useQuery({
    queryKey: ['categories'],
    queryFn: () => api<Category[]>('/categories'),
  })
  const groups = useQuery({
    queryKey: ['groups'],
    queryFn: () => api<Group[]>('/support-groups'),
    enabled: role === 'SUPERVISOR' || role === 'ADMIN',
  })
  const take = useMutation({
    mutationFn: (ticket: TicketSummary) =>
      api(`/tickets/${ticket.id}/take`, { method: 'POST', query: { version: ticket.version } }),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['tickets'] }),
  })

  function update(patch: Record<string, string | string[] | null>) {
    const next = new URLSearchParams(params)
    for (const [key, value] of Object.entries(patch)) {
      next.delete(key)
      if (value === null || value === '' || (Array.isArray(value) && value.length === 0)) {
        continue
      }
      if (Array.isArray(value)) {
        value.forEach((item) => next.append(key, item))
      } else {
        next.set(key, value)
      }
    }
    setParams(next)
  }

  const agents = useQuery({
    queryKey: ['group-agents', query.groupId],
    queryFn: () => api<Member[]>(`/support-groups/${query.groupId}/members`),
    enabled: role !== 'AGENT' && Boolean(query.groupId),
  })

  const columns: TableProps<TicketSummary>['columns'] = [
    sortable('number', 'Номер'),
    { title: 'Тема', dataIndex: 'subject' },
    {
      ...sortable('status', 'Статус'),
      render: (value: TicketStatus) => <StatusTag status={value} />,
    },
    {
      ...sortable('priority', 'Приоритет'),
      render: (value: Priority) => (value ? priorityLabel[value] : '—'),
    },
    {
      title: 'SLA',
      dataIndex: 'slaStatus',
      render: (value: SlaStatus, record) => (
        <SlaBadge status={value} paused={Boolean(record.slaPausedAt)} />
      ),
    },
    {
      ...sortable('resolutionDueAt', 'Срок решения'),
      render: (value: string, record) => (
        <div>
          <div>{formatDateTime(value)}</div>
          <div>{dueHint(value, record.slaPausedAt, record.status)}</div>
        </div>
      ),
    },
    {
      ...sortable('createdAt', 'Создано'),
      render: (value: string) => formatDateTime(value),
    },
    {
      ...sortable('updatedAt', 'Обновлено'),
      render: (value: string) => formatDateTime(value),
    },
    {
      title: '',
      key: 'take',
      render: (_, record) =>
        query.scope === 'unassigned' && record.status === 'NEW' ? (
          <Button
            size="small"
            type="primary"
            loading={take.isPending}
            onClick={(event) => {
              event.stopPropagation()
              take.mutate(record)
            }}
          >
            Взять
          </Button>
        ) : null,
    },
  ]

  function sortable(field: string, title: string) {
    return {
      title,
      dataIndex: field,
      key: field,
      sorter: true,
      sortOrder: columnSort(query.sort, field),
    }
  }

  const tabs =
    role === 'AGENT'
      ? [
          { key: 'mine', label: 'Мои' },
          { key: 'group', label: 'Группа' },
          { key: 'unassigned', label: 'Неназначенные' },
        ]
      : [{ key: 'all', label: 'Все' }]

  return (
    <>
      <Tabs
        activeKey={query.scope}
        items={tabs}
        onChange={(scope) => update({ scope, page: null })}
      />
      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginBottom: 16 }}>
        <Select
          mode="multiple"
          allowClear
          placeholder="Статус"
          style={{ minWidth: 200 }}
          value={query.status}
          options={statuses.map((status) => ({ value: status, label: statusLabel[status] }))}
          onChange={(status) => update({ status, page: null })}
        />
        <Select
          allowClear
          placeholder="Приоритет"
          style={{ width: 150 }}
          value={query.priority}
          options={priorities.map((priority) => ({
            value: priority,
            label: priorityLabel[priority],
          }))}
          onChange={(priority) => update({ priority: priority ?? null, page: null })}
        />
        <Select
          allowClear
          placeholder="Категория"
          style={{ width: 200 }}
          value={query.categoryId}
          options={(categories.data ?? []).map((category) => ({
            value: String(category.id),
            label: category.name,
          }))}
          onChange={(categoryId) => update({ categoryId: categoryId ?? null, page: null })}
        />
        {role !== 'AGENT' ? (
          <>
            <Select
              allowClear
              placeholder="Группа"
              aria-label="Группа"
              style={{ width: 180 }}
              value={query.groupId}
              options={(groups.data ?? []).map((group) => ({
                value: String(group.id),
                label: group.name,
              }))}
              onChange={(groupId) =>
                update({ groupId: groupId ?? null, assigneeId: null, page: null })
              }
            />
            <Select
              allowClear
              disabled={!query.groupId}
              placeholder={query.groupId ? 'Исполнитель' : 'Сначала выберите группу'}
              style={{ width: 240 }}
              aria-label="Исполнитель"
              value={query.assigneeId}
              options={(agents.data ?? []).map((agent) => ({
                value: String(agent.userId),
                label: agent.fullName,
              }))}
              onChange={(assigneeId) => update({ assigneeId: assigneeId ?? null, page: null })}
            />
            <Select
              allowClear
              placeholder="SLA"
              style={{ width: 160 }}
              value={query.slaStatus}
              options={slaStatuses.map((status) => ({ value: status, label: slaLabel[status] }))}
              onChange={(slaStatus) => update({ slaStatus: slaStatus ?? null, page: null })}
            />
          </>
        ) : null}
        <Input.Search
          allowClear
          placeholder="Поиск"
          style={{ width: 220 }}
          value={draft}
          onChange={(event) => setDraft(event.target.value)}
        />
      </div>
      <LoadState
        isLoading={tickets.isLoading}
        isError={tickets.isError}
        isEmpty={isEmptyPage(tickets.data)}
        emptyText="В этой очереди обращений нет."
        onRetry={() => void tickets.refetch()}
      >
        <Table
          rowKey="id"
          columns={columns}
          dataSource={tickets.data?.content ?? []}
          onRow={(record) => ({
            onClick: () => navigate(`/tickets/${record.id}`),
            style: {
              cursor: 'pointer',
              boxShadow: `inset 4px 0 0 ${record.slaStatus ? border[record.slaStatus] : 'transparent'}`,
            },
          })}
          pagination={{
            current: (tickets.data?.page ?? 0) + 1,
            pageSize: tickets.data?.size ?? 20,
            total: tickets.data?.totalElements ?? 0,
          }}
          onChange={(pagination, filters, sorter) => {
            void filters
            const one = Array.isArray(sorter) ? sorter[0] : sorter
            update({
              page: String((pagination.current ?? 1) - 1),
              size: String(pagination.pageSize ?? query.size),
              sort: sortParam(one?.columnKey ?? one?.field, one?.order, 'resolutionDueAt,asc'),
            })
          }}
        />
      </LoadState>
    </>
  )
}
