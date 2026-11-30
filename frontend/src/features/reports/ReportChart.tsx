import { Card, Space, Statistic } from 'antd'
import {
  Bar,
  BarChart,
  CartesianGrid,
  ComposedChart,
  Legend,
  Line,
  LineChart,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'

import type { Report } from './types'

const BLUE = '#1F6FEB'
const RED = '#cf1322'
const GREEN = '#237804'
const COLORS = [BLUE, GREEN, '#ad6800', '#722ed1', '#08979c', RED, '#597ef7', '#7cb305']

export function ReportChart({ data }: { data: Report }) {
  if (data.code === 'R1' && data.rows.length) {
    const groups = new Map<string, { name: string; resolved: number; inTime: number }>()
    for (const row of data.rows) {
      const name = String(row.group_name)
      const item = groups.get(name) ?? { name, resolved: 0, inTime: 0 }
      item.resolved += Number(row.resolved)
      item.inTime += Number(row.in_time)
      groups.set(name, item)
    }
    const chart = [...groups.values()].map(({ name, resolved, inTime }) => ({
      name,
      percent: resolved ? Math.round((1000 * inTime) / resolved) / 10 : 0,
    }))
    return (
      <Card title="Решено в срок по группам" size="small">
        <ResponsiveContainer width="100%" height={Math.max(200, chart.length * 45)}>
          <BarChart layout="vertical" data={chart} margin={{ right: 20 }}>
            <CartesianGrid strokeDasharray="3 3" />
            <XAxis type="number" domain={[0, 100]} unit="%" />
            <YAxis type="category" dataKey="name" width={155} tick={{ fontSize: 11 }} />
            <Tooltip />
            <Bar dataKey="percent" name="В срок, %" fill={BLUE} isAnimationActive={false} />
          </BarChart>
        </ResponsiveContainer>
      </Card>
    )
  }
  if (data.code === 'R2' && data.rows.length) {
    return (
      <Card title="Решённые обращения и оценка по агентам" size="small">
        <ResponsiveContainer width="100%" height={250}>
          <ComposedChart data={data.rows} margin={{ right: 12 }}>
            <CartesianGrid strokeDasharray="3 3" />
            <XAxis dataKey="agent" tick={{ fontSize: 11 }} />
            <YAxis yAxisId="count" allowDecimals={false} width={35} />
            <YAxis yAxisId="rating" orientation="right" domain={[0, 5]} width={30} />
            <Tooltip />
            <Legend />
            <Bar
              yAxisId="count"
              dataKey="resolved"
              name="Решено"
              fill={BLUE}
              isAnimationActive={false}
            />
            <Line
              yAxisId="rating"
              dataKey="csat"
              name="Ср. оценка"
              stroke={GREEN}
              isAnimationActive={false}
            />
          </ComposedChart>
        </ResponsiveContainer>
      </Card>
    )
  }
  if (data.code === 'R3' && (data.rows.length || data.series.some(({ resolved }) => resolved))) {
    return (
      <div className="analytics-grid">
        {data.rows.length ? (
          <Card title="Распределение по категориям" size="small">
            <ResponsiveContainer width="100%" height={270}>
              <PieChart>
                <Pie
                  data={data.rows.map((row, index) => ({
                    ...row,
                    fill: COLORS[index % COLORS.length],
                  }))}
                  dataKey="count"
                  nameKey="category"
                  outerRadius={75}
                  isAnimationActive={false}
                />
                <Tooltip />
                <Legend wrapperStyle={{ fontSize: 11 }} />
              </PieChart>
            </ResponsiveContainer>
          </Card>
        ) : null}
        <Card title="Создано и решено по дням" size="small">
          <ResponsiveContainer width="100%" height={270}>
            <LineChart
              data={data.series.map((point) => ({
                ...point,
                day: point.date.slice(5).split('-').reverse().join('.'),
              }))}
            >
              <CartesianGrid strokeDasharray="3 3" />
              <XAxis dataKey="day" tick={{ fontSize: 11 }} minTickGap={16} />
              <YAxis allowDecimals={false} width={36} />
              <Tooltip />
              <Legend />
              <Line
                dataKey="created"
                name="Создано"
                stroke={BLUE}
                dot={false}
                isAnimationActive={false}
              />
              <Line
                dataKey="resolved"
                name="Решено"
                stroke={GREEN}
                dot={false}
                isAnimationActive={false}
              />
            </LineChart>
          </ResponsiveContainer>
        </Card>
      </div>
    )
  }
  if (data.code === 'R4') {
    const metrics = data.rows.filter((item) =>
      ['accuracy', 'automation', 'deflection'].includes(String(item.key)),
    )
    const statuses = data.rows.filter((item) =>
      ['applied', 'accepted', 'modified', 'rejected', 'failed', 'pending'].includes(
        String(item.key),
      ),
    )
    return (
      <div className="analytics-grid">
        <Card title="Показатели ИИ" size="small">
          <Space orientation="vertical" style={{ width: '100%' }}>
            {metrics.map((item) => (
              <Statistic
                key={String(item.key)}
                title={String(item.metric).replace(/, %$/, '')}
                value={item.value == null ? '—' : Number(item.value)}
                suffix={item.value == null ? '' : '%'}
              />
            ))}
          </Space>
        </Card>
        <Card title="Статусы подсказок" size="small">
          <ResponsiveContainer width="100%" height={240}>
            <BarChart layout="vertical" data={statuses} margin={{ right: 20 }}>
              <CartesianGrid strokeDasharray="3 3" />
              <XAxis type="number" allowDecimals={false} />
              <YAxis type="category" dataKey="metric" width={120} tick={{ fontSize: 11 }} />
              <Tooltip />
              <Bar dataKey="value" name="Количество" fill={BLUE} isAnimationActive={false} />
            </BarChart>
          </ResponsiveContainer>
        </Card>
      </div>
    )
  }
  return null
}
