import { useQuery } from '@tanstack/react-query'
import { Card, Descriptions, List, Steps, Tabs, Typography } from 'antd'
import { useEffect, useRef } from 'react'
import { useParams } from 'react-router'

import { api } from '../../api/client'
import { useSession } from '../../api/session'
import {
  ApiError,
  type TicketDetails,
  type TicketStatus,
  type TicketSummary,
} from '../../api/types'
import { LoadState } from '../../components/LoadState'
import { SlaBadge } from '../../components/SlaBadge'
import { StatusTag } from '../../components/StatusTag'
import { availableActions } from '../../lib/availableActions'
import { dueHint, formatDateTime, formatPaused } from '../../lib/format'
import { channelLabel, historyLabel, priorityLabel, statusLabel } from '../../lib/labels'
import { AiPanel } from '../assistant/AiPanel'
import { CommentBox, TicketActions } from './TicketActions'

const flow: TicketStatus[] = ['NEW', 'ASSIGNED', 'IN_PROGRESS', 'RESOLVED', 'CLOSED']
const ROUTING_WINDOW_MS = 2 * 60 * 1000

/** Новое обращение без исполнителя, созданное меньше двух минут назад: ИИ ещё может его разобрать. */
export function awaitingRouting(card?: TicketSummary, now = Date.now()): boolean {
  if (!card || card.status !== 'NEW' || card.assigneeId != null || !card.createdAt) {
    return false
  }
  return now - new Date(card.createdAt).getTime() < ROUTING_WINDOW_MS
}

export function TicketPage() {
  const { id } = useParams()
  const user = useSession((state) => state.user)
  const talkEnd = useRef<HTMLDivElement>(null)
  const ticket = useQuery({
    queryKey: ['ticket', id],
    queryFn: () => api<TicketDetails>(`/tickets/${id}`),
    // Пока новое обращение ждёт маршрутизации, карточка обновляется сама.
    refetchInterval: (query) => (awaitingRouting(query.state.data?.ticket) ? 3000 : false),
  })
  const card = ticket.data?.ticket
  const staff = user?.role === 'AGENT' || user?.role === 'SUPERVISOR'
  const finalStatus = card?.status === 'CLOSED' || card?.status === 'CANCELLED'
  const current = flow.indexOf(
    card?.status === 'WAITING_CUSTOMER' ? 'IN_PROGRESS' : (card?.status ?? 'NEW'),
  )
  const comments = ticket.data?.comments ?? []
  const canComment = card
    ? availableActions(
        {
          id: user?.id,
          role: user?.role,
          groupIds: user?.role === 'AGENT' && card.groupId != null ? [card.groupId] : [],
        },
        {
          status: card.status,
          clientId: card.clientId,
          assigneeId: card.assigneeId,
          groupId: card.groupId,
          hasFeedback: Boolean(ticket.data?.feedback),
        },
      ).includes('COMMENT')
    : false

  useEffect(() => {
    talkEnd.current?.scrollIntoView({ block: 'nearest' })
  }, [comments.length])

  return (
    <LoadState
      isLoading={ticket.isLoading}
      isError={ticket.isError}
      errorText={ticket.error instanceof ApiError ? ticket.error.detail : undefined}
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
          <div
            style={{
              display: 'grid',
              gridTemplateColumns: staff ? 'minmax(0, 1fr) 320px' : 'minmax(0, 1fr) 240px',
              gap: 24,
            }}
          >
            <div>
              {ticket.data ? <TicketActions details={ticket.data} /> : null}
              <Steps
                current={Math.max(current, 0)}
                status={
                  card.status === 'CANCELLED'
                    ? 'error'
                    : card.status === 'WAITING_CUSTOMER'
                      ? 'wait'
                      : 'process'
                }
                items={flow.map((status) => ({
                  title: statusLabel[status],
                  description:
                    status === 'IN_PROGRESS' && card.status === 'WAITING_CUSTOMER'
                      ? 'Ожидаем клиента'
                      : undefined,
                }))}
              />
              {card.status === 'CANCELLED' ? (
                <Typography.Paragraph type="danger">Обращение отменено</Typography.Paragraph>
              ) : null}
              <Descriptions bordered size="small" column={2} style={{ marginTop: 16 }}>
                <Descriptions.Item label="Клиент">{card.clientName}</Descriptions.Item>
                <Descriptions.Item label="Категория">{card.categoryName || '—'}</Descriptions.Item>
                <Descriptions.Item label="Группа">{card.groupName || '—'}</Descriptions.Item>
                <Descriptions.Item label="Исполнитель">
                  {card.assigneeName || '—'}
                </Descriptions.Item>
                <Descriptions.Item label="Канал">
                  {card.channel ? channelLabel[card.channel] : '—'}
                </Descriptions.Item>
                <Descriptions.Item label="Создано">
                  {formatDateTime(card.createdAt)}
                </Descriptions.Item>
                <Descriptions.Item label="Срок первого ответа">
                  {formatDateTime(card.firstResponseDueAt)}
                </Descriptions.Item>
                <Descriptions.Item label="Срок решения">
                  {formatDateTime(card.resolutionDueAt)}{' '}
                  {dueHint(card.resolutionDueAt, card.slaPausedAt, card.status)}
                </Descriptions.Item>
                <Descriptions.Item label="Эскалация">{card.escalationLevel ?? 0}</Descriptions.Item>
                <Descriptions.Item label="Переоткрытий">{card.reopenCount ?? 0}</Descriptions.Item>
                <Descriptions.Item label="Накопленная пауза">
                  {formatPaused(card.slaPausedMinutes)}
                </Descriptions.Item>
              </Descriptions>
              <Tabs
                style={{ marginTop: 16 }}
                items={[
                  {
                    key: 'talk',
                    label: 'Переписка',
                    children: (
                      <>
                        <List
                          dataSource={comments}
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
                                    {comment.visibility === 'INTERNAL' ? (
                                      <div>Только для сотрудников</div>
                                    ) : null}
                                    {comment.body}
                                  </div>
                                }
                              />
                            </List.Item>
                          )}
                        />
                        <div ref={talkEnd} />
                        {canComment && card.id ? (
                          <CommentBox
                            ticketId={card.id}
                            staff={user?.role !== 'CLIENT'}
                            canDraft={staff && !finalStatus}
                          />
                        ) : null}
                      </>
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
                              description={[
                                event.actorName,
                                event.oldValue,
                                event.newValue,
                                event.comment,
                              ]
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
            <aside>
              {staff && card.id ? (
                <AiPanel ticket={card} analysing={awaitingRouting(card)} />
              ) : null}
            </aside>
          </div>
        </>
      ) : null}
    </LoadState>
  )
}
