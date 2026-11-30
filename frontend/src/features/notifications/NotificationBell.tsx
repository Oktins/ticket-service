import { BellOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Badge, Button, Empty, Popover, Spin, Typography } from 'antd'
import { useState } from 'react'
import { useNavigate } from 'react-router'

import { api } from '../../api/client'
import type { Notification, NotificationPage } from '../../api/types'
import { fromNow } from '../../lib/format'

const POLL_MS = 30_000

/**
 * Колокольчик уведомлений в шапке (UC-23): счётчик непрочитанных с опросом раз в 30 с
 * (на скрытой вкладке TanStack Query опрос приостанавливает) и список последних десяти.
 */
export function NotificationBell() {
  const client = useQueryClient()
  const navigate = useNavigate()
  const [open, setOpen] = useState(false)
  const unread = useQuery({
    queryKey: ['notifications', 'unread-count'],
    queryFn: () => api<{ count?: number }>('/notifications/unread-count'),
    refetchInterval: POLL_MS,
    refetchIntervalInBackground: false,
    meta: { silent: true },
  })
  const latest = useQuery({
    queryKey: ['notifications', 'latest'],
    queryFn: () => api<NotificationPage>('/notifications', { query: { size: 10 } }),
    enabled: open,
    meta: { silent: true },
  })
  const refresh = () => client.invalidateQueries({ queryKey: ['notifications'] })
  const read = useMutation({
    mutationFn: (id: number) => api(`/notifications/${id}/read`, { method: 'POST' }),
    onSettled: refresh,
  })
  const readAll = useMutation({
    mutationFn: () => api('/notifications/read-all', { method: 'POST' }),
    onSettled: refresh,
  })
  const count = unread.data?.count ?? 0

  function openNotification(item: Notification) {
    if (!item.read && item.id != null) {
      read.mutate(item.id)
    }
    setOpen(false)
    if (item.ticketId != null) {
      navigate(`/tickets/${item.ticketId}`)
    }
  }

  const items = latest.data?.content ?? []
  const content = (
    <div style={{ width: 360 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <Typography.Text strong>Уведомления</Typography.Text>
        <Button
          type="link"
          size="small"
          disabled={count === 0}
          loading={readAll.isPending}
          onClick={() => readAll.mutate()}
        >
          Прочитать все
        </Button>
      </div>
      {latest.isLoading ? (
        <Spin style={{ display: 'block', margin: '16px auto' }} />
      ) : items.length === 0 ? (
        <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Уведомлений пока нет" />
      ) : (
        <ul className="content-list notification-list">
          {items.map((item) => (
            <li key={item.id}>
              <button
                className="notification-item"
                type="button"
                data-unread={!item.read}
                onClick={() => openNotification(item)}
              >
                <Typography.Text strong>{item.title}</Typography.Text>
                <span>{item.message}</span>
                <Typography.Text type="secondary">{fromNow(item.createdAt)}</Typography.Text>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )

  return (
    <Popover
      content={content}
      trigger="click"
      placement="bottomRight"
      open={open}
      onOpenChange={setOpen}
    >
      <Badge count={count} size="small" overflowCount={99}>
        <Button
          type="text"
          shape="circle"
          icon={<BellOutlined />}
          aria-label={count > 0 ? `Уведомления, непрочитанных: ${count}` : 'Уведомления'}
        />
      </Badge>
    </Popover>
  )
}
