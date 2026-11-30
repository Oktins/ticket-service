import { useMutation, useQuery } from '@tanstack/react-query'
import { Button, Card, DatePicker, Space, Table, Tabs, Typography } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { useState } from 'react'

import { api, apiResponse } from '../../api/client'
import type { Priority } from '../../api/types'
import { LoadState } from '../../components/LoadState'
import { MINSK } from '../../lib/format'
import { priorityLabel } from '../../lib/labels'
import { GroupFilter } from './GroupFilter'
import { ReportChart } from './ReportChart'
import { reportTitle, type ColumnType, type Report, type ReportCode, type ReportRow } from './types'

type DateRange = [Dayjs, Dayjs]

function today(): Dayjs {
  return dayjs(dayjs().tz(MINSK).format('YYYY-MM-DD'))
}

function params(range: DateRange, groupId?: number) {
  return { from: range[0].format('YYYY-MM-DD'), to: range[1].format('YYYY-MM-DD'), groupId }
}

export function ReportsPage() {
  const [code, setCode] = useState<ReportCode>('R1')
  const [range, setRange] = useState<DateRange>(() => [today().subtract(29, 'day'), today()])
  const [groupId, setGroupId] = useState<number>()
  const [filters, setFilters] = useState(() => params(range))
  const report = useQuery({
    queryKey: ['reports', code, filters],
    queryFn: () => api<Report>(`/reports/${code}`, { query: filters }),
  })
  const download = useMutation({
    mutationFn: async () => {
      const response = await apiResponse(`/reports/${code}/export`, {
        query: { ...filters, format: 'csv' },
      })
      const objectUrl = URL.createObjectURL(await response.blob())
      try {
        const anchor = document.createElement('a')
        anchor.href = objectUrl
        anchor.download =
          response.headers.get('Content-Disposition')?.match(/filename="?([^";]+)"?/i)?.[1] ??
          `${code}_${filters.from}_${filters.to}.csv`
        document.body.append(anchor)
        anchor.click()
        anchor.remove()
      } finally {
        window.setTimeout(() => URL.revokeObjectURL(objectUrl), 0)
      }
    },
  })
  const data = report.data
  const rows = data?.totals && data.rows.length ? [...data.rows, data.totals] : (data?.rows ?? [])

  return (
    <Space orientation="vertical" size="large" style={{ width: '100%' }}>
      <Typography.Title level={3} style={{ margin: 0 }}>
        Отчёты
      </Typography.Title>
      <Tabs
        activeKey={code}
        onChange={(value) => setCode(value as ReportCode)}
        items={Object.entries(reportTitle).map(([key, title]) => ({
          key,
          label: `${key} · ${title}`,
        }))}
      />
      <Space wrap>
        <DatePicker.RangePicker
          value={range}
          allowClear={false}
          format="DD.MM.YYYY"
          onChange={(value) => {
            if (value?.[0] && value[1]) setRange([value[0], value[1]])
          }}
          presets={[
            { label: '7 дней', value: [today().subtract(6, 'day'), today()] },
            { label: '30 дней', value: [today().subtract(29, 'day'), today()] },
            { label: 'Текущий месяц', value: [today().startOf('month'), today()] },
          ]}
        />
        <GroupFilter value={groupId} onChange={setGroupId} />
        <Button
          type="primary"
          loading={report.isFetching}
          onClick={() => {
            const next = params(range, groupId)
            if (JSON.stringify(next) === JSON.stringify(filters)) void report.refetch()
            else setFilters(next)
          }}
        >
          Сформировать
        </Button>
        <Button disabled={!data} loading={download.isPending} onClick={() => download.mutate()}>
          Экспорт CSV
        </Button>
      </Space>
      <LoadState
        isLoading={report.isPending}
        isError={report.isError}
        emptyText=""
        onRetry={() => void report.refetch()}
      >
        {data ? (
          <>
            <ReportChart data={data} />
            <Card title={data.title} size="small">
              {code === 'R4' && filters.groupId != null ? (
                <Typography.Paragraph type="secondary">
                  Показатели самообслуживания рассчитаны по всем группам.
                </Typography.Paragraph>
              ) : null}
              <Table<ReportRow>
                size="small"
                scroll={{ x: 'max-content' }}
                dataSource={rows}
                rowKey={(row) =>
                  [row.group_name, row.priority, row.agent_id, row.category, row.key].join('|')
                }
                locale={{ emptyText: 'Нет данных за выбранный период' }}
                pagination={false}
                columns={data.columns.map((column) => ({
                  key: column.key,
                  dataIndex: column.key,
                  title: column.title,
                  align: column.type === 'STRING' ? 'left' : 'right',
                  render: (value: unknown) => formatCell(value, column.type, column.key),
                }))}
              />
            </Card>
          </>
        ) : null}
      </LoadState>
    </Space>
  )
}

function formatCell(value: unknown, type: ColumnType, key: string): string {
  if (value == null) return '—'
  if (key === 'priority') return priorityLabel[value as Priority] ?? String(value)
  if (type === 'STRING') return String(value)
  const formatted = new Intl.NumberFormat('ru-RU', {
    maximumFractionDigits: type === 'INT' ? 0 : 2,
  }).format(Number(value))
  return type === 'PERCENT' ? `${formatted} %` : formatted
}
