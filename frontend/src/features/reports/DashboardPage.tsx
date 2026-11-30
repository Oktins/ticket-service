import { useQuery } from '@tanstack/react-query'
import { Card, Space, Statistic, Table, Typography } from 'antd'
import { useState } from 'react'
import { Link } from 'react-router'
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'

import { api } from '../../api/client'
import { LoadState } from '../../components/LoadState'
import { formatDateTime, formatPaused } from '../../lib/format'
import { priorityLabel } from '../../lib/labels'
import { GroupFilter } from './GroupFilter'
import type { Dashboard, DueTicket } from './types'

const counters: Array<{ key: keyof Dashboard['counters']; title: string; color?: string }> = [
  { key: 'active', title: 'Активные' },
  { key: 'onTrack', title: 'В срок', color: '#237804' },
  { key: 'atRisk', title: 'Под угрозой', color: '#ad6800' },
  { key: 'breached', title: 'SLA нарушен', color: '#a8071a' },
  { key: 'waitingCustomer', title: 'Ожидают клиента' },
  { key: 'unassigned', title: 'Без исполнителя' },
]

export function DashboardPage() {
  const [groupId, setGroupId] = useState<number>()
  const query = useQuery({
    queryKey: ['dashboard', groupId],
    queryFn: () => api<Dashboard>('/dashboard/sla', { query: { groupId } }),
    refetchInterval: 60_000,
  })
  const data = query.data

  return (
    <Space orientation="vertical" size="large" style={{ width: '100%' }}>
      <Typography.Title level={3} style={{ margin: 0 }}>
        Дашборд SLA
      </Typography.Title>
      <Space wrap>
        <GroupFilter value={groupId} onChange={setGroupId} />
        {data ? (
          <Typography.Text type="secondary">
            Обновлено в {formatDateTime(data.generatedAt).slice(-5)}
          </Typography.Text>
        ) : null}
      </Space>
      <LoadState
        isLoading={query.isPending}
        isError={query.isError}
        emptyText=""
        onRetry={() => void query.refetch()}
      >
        {data ? (
          <>
            <div className="analytics-counters">
              {counters.map(({ key, title, color }) => (
                <Card key={key} size="small">
                  <Statistic
                    title={title}
                    value={data.counters[key]}
                    styles={{ content: { color } }}
                  />
                </Card>
              ))}
            </div>
            <div className="analytics-grid">
              <DueList title="Под угрозой" rows={data.atRisk} />
              <DueList title="Нарушено" rows={data.breached} breached />
            </div>
            <div className="analytics-grid">
              <Card title="Нагрузка агентов" size="small">
                <ResponsiveContainer
                  width="100%"
                  height={Math.max(220, data.agentLoad.length * 38)}
                >
                  <BarChart layout="vertical" data={data.agentLoad} margin={{ right: 20 }}>
                    <CartesianGrid strokeDasharray="3 3" />
                    <XAxis type="number" allowDecimals={false} domain={[0, 'auto']} />
                    <YAxis type="category" dataKey="fullName" width={115} tick={{ fontSize: 11 }} />
                    <Tooltip />
                    {data.agentLoad[0] ? (
                      <ReferenceLine
                        x={data.agentLoad[0].limit}
                        stroke="#ad6800"
                        label="Лимит"
                        ifOverflow="extendDomain"
                      />
                    ) : null}
                    <Bar
                      dataKey="active"
                      name="Активные"
                      fill="#1F6FEB"
                      isAnimationActive={false}
                    />
                  </BarChart>
                </ResponsiveContainer>
              </Card>
              <Card title="По приоритетам" size="small">
                <ResponsiveContainer width="100%" height={220}>
                  <BarChart
                    data={data.byPriority.map((item) => ({
                      ...item,
                      label: priorityLabel[item.priority],
                    }))}
                  >
                    <CartesianGrid strokeDasharray="3 3" />
                    <XAxis dataKey="label" tick={{ fontSize: 11 }} />
                    <YAxis allowDecimals={false} width={33} />
                    <Tooltip />
                    <Legend />
                    <Bar
                      dataKey="active"
                      name="Активные"
                      fill="#1F6FEB"
                      isAnimationActive={false}
                    />
                    <Bar
                      dataKey="breached"
                      name="SLA нарушен"
                      fill="#cf1322"
                      isAnimationActive={false}
                    />
                  </BarChart>
                </ResponsiveContainer>
              </Card>
            </div>
          </>
        ) : null}
      </LoadState>
    </Space>
  )
}

function DueList({
  title,
  rows,
  breached,
}: {
  title: string
  rows: DueTicket[]
  breached?: boolean
}) {
  return (
    <Card title={title} size="small">
      <Table<DueTicket>
        rowKey="id"
        size="small"
        pagination={{ pageSize: 5, hideOnSinglePage: true }}
        dataSource={rows}
        locale={{ emptyText: 'Нет обращений' }}
        columns={[
          {
            title: 'Обращение',
            render: (_, ticket) => (
              <Link to={`/tickets/${ticket.id}`}>
                {ticket.number} {ticket.subject}
              </Link>
            ),
          },
          { title: 'Исполнитель', render: (_, ticket) => ticket.assigneeName ?? 'Не назначен' },
          {
            title: breached ? 'Просрочка' : 'Срок решения',
            render: (_, ticket) =>
              breached
                ? `${formatPaused(ticket.overdueMinutes)} (раб.)`
                : formatDateTime(ticket.resolutionDueAt),
          },
        ]}
      />
    </Card>
  )
}
