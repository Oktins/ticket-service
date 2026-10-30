import { useQuery } from '@tanstack/react-query'
import { Card, Descriptions, List, Steps, Tabs, Typography } from 'antd'
import { useParams } from 'react-router'

import { api } from '../../api/client'
import type { TicketDetails, TicketStatus } from '../../api/types'
import { LoadState } from '../../components/LoadState'
import { SlaBadge } from '../../components/SlaBadge'
import { StatusTag } from '../../components/StatusTag'
import { formatDateTime, formatPaused } from '../../lib/format'
import { channelLabel, historyLabel, priorityLabel, statusLabel } from '../../lib/labels'
import { TicketActions } from './TicketActions'

const flow: TicketStatus[] = ['NEW', 'ASSIGNED', 'IN_PROGRESS', 'RESOLVED', 'CLOSED']

export function TicketPage() {
  const { id } = useParams()
  const ticket = useQuery({
    queryKey: ['ticket', id],
    queryFn: () => api<TicketDetails>(`/tickets/${id}`),
  })
  const card = ticket.data?.ticket
  const current = flow.indexOf(card?.status === 'WAITING_CUSTOMER' ? 'IN_PROGRESS' : (card?.status ?? 'NEW'))

  return (
    <LoadState
      isLoading={ticket.isLoading}
      isError={ticket.isError}
      emptyText=""
      onRetry={() => void ticket.refetch()}
    >
      {card ? (
        <>
          <Typography.Title level={3}>
            {card.number} {card.subject}
          </Typography.Title>
          <div style={{ display: 'flex', gap: 8, marginBottom: 16 }}>
            <StatusTag status={card.status} />
            <span>{card.priority ? priorityLabel[card.priority] : ''}</span>
            <SlaBadge status={card.slaStatus} paused={Boolean(card.slaPausedAt)} />
          </div>
          <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1fr) 240px', gap: 24 }}>
          <div>
          {ticket.data ? <TicketActions details={ticket.data} /> : null}
          <Steps
            current={Math.max(current, 0)}
            status={card.status === 'CANCELLED' ? 'error' : card.status === 'WAITING_CUSTOMER' ? 'wait' : 'process'}
            items={flow.map((status) => ({
              title: statusLabel[status],
              description:
                status === 'IN_PROGRESS' && card.status === 'WAITING_CUSTOMER' ? 'Ожидаем клиента' : undefined,
            }))}
          />
          {card.status === 'CANCELLED' ? (
            <Typography.Paragraph type="danger">Обращение отменено</Typography.Paragraph>
          ) : null}
          <Descriptions bordered size="small" column={2} style={{ marginTop: 16 }}>
            <Descriptions.Item label="Клиент">{card.clientName}</Descriptions.Item>
            <Descriptions.Item label="Категория">{card.categoryName || '—'}</Descriptions.Item>
            <Descriptions.Item label="Группа">{card.groupName || '—'}</Descriptions.Item>
            <Descriptions.Item label="Исполнитель">{card.assigneeName || '—'}</Descriptions.Item>
            <Descriptions.Item label="Канал">
              {card.channel ? channelLabel[card.channel] : '—'}
            </Descriptions.Item>
            <Descriptions.Item label="Создано">{formatDateTime(card.createdAt)}</Descriptions.Item>
            <Descriptions.Item label="Срок первого ответа">{formatDateTime(card.firstResponseDueAt)}</Descriptions.Item>
            <Descriptions.Item label="Срок решения">{formatDateTime(card.resolutionDueAt)}</Descriptions.Item>
            <Descriptions.Item label="Эскалация">{card.escalationLevel ?? 0}</Descriptions.Item>
            <Descriptions.Item label="Переоткрытий">{card.reopenCount ?? 0}</Descriptions.Item>
            <Descriptions.Item label="Накопленная пауза">{formatPaused(card.slaPausedMinutes)}</Descriptions.Item>
          </Descriptions>
          <Tabs
            style={{ marginTop: 16 }}
            items={[
              {
                key: 'talk',
                label: 'Переписка',
                children: (
                  <List
                    dataSource={ticket.data?.comments ?? []}
                    locale={{ emptyText: 'Сообщений пока нет' }}
                    renderItem={(comment) => (
                      <List.Item>
                        <List.Item.Meta
                          title={`${comment.authorName ?? '—'} · ${formatDateTime(comment.createdAt)}`}
                          description={
                            <div
                              style={
                                comment.visibility === 'INTERNAL'
                                  ? { background: '#fff7e6', padding: 8 }
                                  : undefined
                              }
                            >
                              {comment.visibility === 'INTERNAL' ? <div>Только для сотрудников</div> : null}
                              {comment.body}
                            </div>
                          }
                        />
                      </List.Item>
                    )}
                  />
                ),
              },
              {
                key: 'history',
                label: 'История',
                children: (
                  <List
                    dataSource={ticket.data?.history ?? []}
                    locale={{ emptyText: 'История пуста' }}
                    renderItem={(event) => (
                      <List.Item>
                        <List.Item.Meta
                          title={`${event.eventType ? historyLabel[event.eventType] : 'Событие'} · ${formatDateTime(event.createdAt)}`}
                          description={[event.actorName, event.oldValue, event.newValue, event.comment]
                            .filter(Boolean)
                            .join(' · ')}
                        />
                      </List.Item>
                    )}
                  />
                ),
              },
            ]}
          />
          {ticket.data?.feedback ? (
            <Card size="small" title="Оценка" style={{ marginTop: 16 }}>
              {ticket.data.feedback.rating} из 5. {ticket.data.feedback.comment}
            </Card>
          ) : null}
          </div>
          <aside />
          </div>
        </>
      ) : null}
    </LoadState>
  )
}
