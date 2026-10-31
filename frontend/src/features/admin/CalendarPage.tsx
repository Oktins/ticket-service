import { useMutation, useQuery } from '@tanstack/react-query'
import { Alert, Button, Modal, Select, Space, Tooltip, Typography } from 'antd'
import dayjs from 'dayjs'
import { useState } from 'react'

import { api } from '../../api/client'
import { ApiError, type CalendarDay, type DayType } from '../../api/types'
import { queryClient } from '../../app/queryClient'
import { LoadState } from '../../components/LoadState'
import { calendarSourceLabel, dayTypeLabel } from '../../lib/labels'

const color: Record<DayType, string> = {
  WORKING: '#f6ffed',
  NON_WORKING: '#fff1f0',
  SHORTENED: '#fff7e6',
}

export function CalendarPage() {
  const [year, setYear] = useState(dayjs().year())
  const [picked, setPicked] = useState<CalendarDay | null>(null)
  const [syncError, setSyncError] = useState<string | null>(null)
  const days = useQuery({
    queryKey: ['calendar', year],
    queryFn: () => api<CalendarDay[]>('/admin/calendar', { query: { year } }),
  })
  const sync = useMutation({
    mutationFn: () => api(`/admin/calendar/sync`, { method: 'POST', query: { year } }),
    onSuccess: async () => {
      setSyncError(null)
      await queryClient.invalidateQueries({ queryKey: ['calendar', year] })
    },
    onError: (error) => {
      if (error instanceof ApiError && error.code === 'EXTERNAL_SERVICE_UNAVAILABLE') {
        setSyncError(
          'Внешний календарь недоступен. Действуют правила по умолчанию: суббота и воскресенье — выходные.',
        )
        return
      }
      setSyncError(
        error instanceof ApiError ? error.detail : 'Не удалось синхронизировать календарь',
      )
    },
  })
  const override = useMutation({
    mutationFn: (dayType: DayType) =>
      api(`/admin/calendar/${picked?.date}`, { method: 'PUT', body: { dayType } }),
    onSuccess: async () => {
      setPicked(null)
      await queryClient.invalidateQueries({ queryKey: ['calendar', year] })
    },
  })
  const byDate = new Map((days.data ?? []).map((day) => [day.date, day]))

  return (
    <>
      <Space style={{ marginBottom: 16 }}>
        <Select
          value={year}
          style={{ width: 120 }}
          options={[year - 1, year, year + 1].map((value) => ({ value, label: String(value) }))}
          onChange={setYear}
        />
        <Button type="primary" loading={sync.isPending} onClick={() => sync.mutate()}>
          Синхронизировать год
        </Button>
      </Space>
      {syncError ? (
        <Alert type="warning" showIcon title={syncError} style={{ marginBottom: 16 }} />
      ) : null}
      <LoadState
        isLoading={days.isLoading}
        isError={days.isError}
        emptyText="Календарь пуст"
        onRetry={() => void days.refetch()}
      >
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: 16 }}>
          {Array.from({ length: 12 }, (_, month) => (
            <Month key={month} year={year} month={month} byDate={byDate} onPick={setPicked} />
          ))}
        </div>
      </LoadState>
      <Modal
        title={picked?.date}
        open={picked !== null}
        onCancel={() => setPicked(null)}
        footer={null}
      >
        <Typography.Paragraph>
          Сейчас: {picked?.dayType ? dayTypeLabel[picked.dayType] : '—'}
        </Typography.Paragraph>
        <Space>
          {(Object.keys(dayTypeLabel) as DayType[]).map((dayType) => (
            <Button
              key={dayType}
              onClick={() => override.mutate(dayType)}
              loading={override.isPending}
            >
              {dayTypeLabel[dayType]}
            </Button>
          ))}
        </Space>
      </Modal>
    </>
  )
}

function Month({
  year,
  month,
  byDate,
  onPick,
}: {
  year: number
  month: number
  byDate: Map<string | undefined, CalendarDay>
  onPick: (day: CalendarDay) => void
}) {
  const start = dayjs().year(year).month(month).date(1)
  const days = start.daysInMonth()
  return (
    <div>
      <Typography.Text strong>{start.format('MMMM')}</Typography.Text>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(7, 1fr)', gap: 4, marginTop: 8 }}>
        {Array.from({ length: days }, (_, index) => {
          const date = start.date(index + 1).format('YYYY-MM-DD')
          const day = byDate.get(date)
          const type = day?.dayType ?? 'WORKING'
          return (
            <Tooltip
              key={date}
              title={`${dayTypeLabel[type]}. ${calendarSourceLabel[day?.source ?? ''] ?? day?.source ?? ''}`}
            >
              <button
                type="button"
                onClick={() => day && onPick(day)}
                style={{
                  border: '1px solid #f0f0f0',
                  background: color[type],
                  cursor: 'pointer',
                  padding: 4,
                }}
              >
                {index + 1}
              </button>
            </Tooltip>
          )
        })}
      </div>
    </div>
  )
}
