import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Alert,
  Button,
  Form,
  Input,
  Modal,
  Rate,
  Select,
  Space,
  Spin,
  Switch,
  Tag,
  Typography,
} from 'antd'
import { useState } from 'react'

import { api } from '../../api/client'
import { useSession } from '../../api/session'
import {
  ApiError,
  type AiSuggestion,
  type Category,
  type Group,
  type Member,
  type Priority,
  type TicketDetails,
} from '../../api/types'
import { queryClient } from '../../app/queryClient'
import { availableActions, type Action } from '../../lib/availableActions'
import { priorities, priorityLabel } from '../../lib/labels'
import { notifySuccess } from '../../lib/notify'

const label: Partial<Record<Action, string>> = {
  TAKE: 'Взять',
  START: 'Начать работу',
  WAIT_CUSTOMER: 'Запросить информацию',
  RESOLVE: 'Решить',
  RESUME: 'Возобновить',
  ESCALATE: 'Эскалировать',
  REASSIGN: 'Переназначить',
  CLOSE: 'Подтвердить решение',
  REOPEN: 'Вернуть в работу',
  CANCEL: 'Отменить обращение',
  CLASSIFY: 'Изменить классификацию',
  RATE: 'Оценить',
}

export function TicketActions({ details }: { details: TicketDetails }) {
  const user = useSession((state) => state.user)
  const card = details.ticket
  if (!card?.id) {
    return null
  }
  const actions = availableActions(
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
      hasFeedback: Boolean(details.feedback),
    },
  )
  return (
    <Space wrap style={{ marginBottom: 16 }}>
      {actions
        .filter((action) => action !== 'COMMENT')
        .map((action) => (
          <ActionButton key={action} action={action} details={details} />
        ))}
    </Space>
  )
}

function ActionButton({ action, details }: { action: Action; details: TicketDetails }) {
  const card = details.ticket!
  const [open, setOpen] = useState(false)
  const refresh = async () => {
    await queryClient.invalidateQueries({ queryKey: ['ticket', String(card.id)] })
    await queryClient.invalidateQueries({ queryKey: ['tickets'] })
  }
  const simple = useMutation({
    mutationFn: async () => {
      if (action === 'TAKE') {
        return api(`/tickets/${card.id}/take`, { method: 'POST', query: { version: card.version } })
      }
      return api(`/tickets/${card.id}/transitions`, {
        method: 'POST',
        body: { action, version: card.version },
      })
    },
    onSuccess: async () => {
      notifySuccess('Действие выполнено')
      await refresh()
    },
  })
  if (action === 'START' || action === 'RESUME' || action === 'CLOSE' || action === 'TAKE') {
    return (
      <Button type="primary" loading={simple.isPending} onClick={() => simple.mutate()}>
        {label[action]}
      </Button>
    )
  }
  return (
    <>
      <Button onClick={() => setOpen(true)}>{label[action]}</Button>
      <Modal
        title={label[action]}
        open={open}
        onCancel={() => setOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <ActionForm
          action={action}
          details={details}
          onDone={async () => {
            setOpen(false)
            await refresh()
          }}
        />
      </Modal>
    </>
  )
}

function ActionForm({
  action,
  details,
  onDone,
}: {
  action: Action
  details: TicketDetails
  onDone: () => Promise<void>
}) {
  const card = details.ticket!
  const [text, setText] = useState('')
  const [groupId, setGroupId] = useState<number | null>(null)
  const [assigneeId, setAssigneeId] = useState<number | null>(null)
  const [categoryId, setCategoryId] = useState<number | undefined>(card.categoryId)
  const [priority, setPriority] = useState<Priority | undefined>(card.priority)
  const [rating, setRating] = useState(5)
  const groups = useQuery({
    queryKey: ['groups'],
    queryFn: () => api<Group[]>('/support-groups'),
    enabled: action === 'ESCALATE',
  })
  const agents = useQuery({
    queryKey: ['group-agents', card.groupId],
    queryFn: () => api<Member[]>(`/support-groups/${card.groupId}/members`),
    enabled: action === 'REASSIGN' && card.groupId != null,
  })
  const categories = useQuery({
    queryKey: ['categories'],
    queryFn: () => api<Category[]>('/categories'),
    enabled: action === 'CLASSIFY',
  })
  const submit = useMutation({
    mutationFn: async () => {
      if (action === 'WAIT_CUSTOMER' || action === 'RESOLVE') {
        return api(`/tickets/${card.id}/transitions`, {
          method: 'POST',
          body: { action, comment: text.trim(), version: card.version },
        })
      }
      if (action === 'REOPEN' || action === 'CANCEL') {
        return api(`/tickets/${card.id}/transitions`, {
          method: 'POST',
          body: { action, reason: text.trim(), version: card.version },
        })
      }
      if (action === 'ESCALATE') {
        return api(`/tickets/${card.id}/escalate`, {
          method: 'POST',
          body: { groupId, reason: text.trim(), version: card.version },
        })
      }
      if (action === 'REASSIGN') {
        return api(`/tickets/${card.id}/assign`, {
          method: 'POST',
          body: { assigneeId, version: card.version },
        })
      }
      if (action === 'CLASSIFY') {
        return api(`/tickets/${card.id}/classification`, {
          method: 'PATCH',
          body: { categoryId, priority, reason: text.trim(), version: card.version },
        })
      }
      return api(`/tickets/${card.id}/feedback`, {
        method: 'POST',
        body: { rating, comment: text.trim() || null },
      })
    },
    onSuccess: async () => {
      notifySuccess('Сохранено')
      await onDone()
    },
  })
  const needsText =
    action === 'WAIT_CUSTOMER' ||
    action === 'RESOLVE' ||
    action === 'REOPEN' ||
    action === 'CANCEL' ||
    action === 'ESCALATE' ||
    action === 'CLASSIFY'
  const disabled =
    (needsText && text.trim().length === 0) ||
    (action === 'ESCALATE' && (groupId == null || groupId === card.groupId)) ||
    (action === 'REASSIGN' && assigneeId == null) ||
    (action === 'RATE' && rating < 1)
  return (
    <Form layout="vertical" onFinish={() => submit.mutate()}>
      {action === 'ESCALATE' ? (
        <Form.Item label="Новая группа">
          <Select
            value={groupId ?? undefined}
            options={(groups.data ?? [])
              .filter((group) => group.id !== card.groupId)
              .map((group) => ({ value: group.id, label: group.name }))}
            onChange={setGroupId}
          />
        </Form.Item>
      ) : null}
      {action === 'REASSIGN' ? (
        <Form.Item label="Агент">
          <Select
            aria-label="Агент"
            value={assigneeId ?? undefined}
            options={(agents.data ?? []).map((agent) => ({
              value: agent.userId,
              label: agent.fullName,
            }))}
            onChange={setAssigneeId}
          />
        </Form.Item>
      ) : null}
      {action === 'CLASSIFY' ? (
        <>
          <Form.Item label="Категория">
            <Select
              allowClear
              value={categoryId}
              options={(categories.data ?? []).map((category) => ({
                value: category.id,
                label: category.name,
              }))}
              onChange={setCategoryId}
            />
          </Form.Item>
          <Form.Item label="Приоритет">
            <Select
              allowClear
              value={priority}
              options={priorities.map((item) => ({ value: item, label: priorityLabel[item] }))}
              onChange={setPriority}
            />
          </Form.Item>
        </>
      ) : null}
      {action === 'RATE' ? (
        <Form.Item label="Оценка">
          <Rate allowClear={false} value={rating} onChange={setRating} />
        </Form.Item>
      ) : null}
      {action !== 'REASSIGN' ? (
        <Form.Item label={action === 'RATE' ? 'Комментарий' : 'Комментарий или причина'}>
          <Input.TextArea
            aria-label={action === 'RATE' ? 'Комментарий' : 'Комментарий или причина'}
            value={text}
            maxLength={action === 'RATE' ? 1000 : 5000}
            onChange={(event) => setText(event.target.value)}
          />
        </Form.Item>
      ) : null}
      <Button type="primary" htmlType="submit" disabled={disabled} loading={submit.isPending}>
        Подтвердить
      </Button>
    </Form>
  )
}

export function CommentBox({
  ticketId,
  staff,
  canDraft = false,
}: {
  ticketId: number
  staff: boolean
  canDraft?: boolean
}) {
  const client = useQueryClient()
  const [body, setBody] = useState('')
  const [internal, setInternal] = useState(false)
  const [draft, setDraft] = useState<AiSuggestion | null>(null)
  const generate = useMutation({
    meta: { silent: true },
    mutationFn: () => api<AiSuggestion>(`/tickets/${ticketId}/ai/reply-draft`, { method: 'POST' }),
    onSuccess: (suggestion) => {
      setDraft(suggestion)
      setBody(suggestion.generatedText ?? '')
      setInternal(false)
    },
  })
  const discard = useMutation({
    meta: { silent: true },
    mutationFn: () =>
      api(`/ai-suggestions/${draft?.id}/decision`, {
        method: 'POST',
        body: { decision: 'REJECT' },
      }),
    onSettled: () => {
      setDraft(null)
      setBody('')
    },
  })
  const send = useMutation({
    mutationFn: () =>
      api(`/tickets/${ticketId}/comments`, {
        method: 'POST',
        body: {
          body: body.trim(),
          visibility: internal ? 'INTERNAL' : 'PUBLIC',
          ...(draft?.id != null ? { aiSuggestionId: draft.id } : {}),
        },
      }),
    onSuccess: async () => {
      setBody('')
      setDraft(null)
      notifySuccess('Комментарий добавлен')
      await client.invalidateQueries({ queryKey: ['ticket', String(ticketId)] })
      await client.invalidateQueries({ queryKey: ['tickets'] })
    },
  })
  const unavailable = generate.error instanceof ApiError && generate.error.status === 503
  return (
    <Form layout="vertical" style={{ width: '100%' }} onFinish={() => send.mutate()}>
      {generate.isPending ? (
        <Space style={{ marginBottom: 8 }}>
          <Spin size="small" />
          <span>ИИ готовит черновик…</span>
        </Space>
      ) : null}
      {generate.isError ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 8 }}
          title={
            unavailable
              ? 'ИИ-ассистент недоступен, ответьте вручную'
              : generate.error instanceof ApiError
                ? generate.error.detail
                : 'Не удалось получить черновик'
          }
        />
      ) : null}
      {draft ? (
        <div style={{ marginBottom: 8 }}>
          <Tag color="purple">Черновик ИИ</Tag>
          <Typography.Text type="secondary">
            Проверьте текст: клиент увидит его только после отправки.
          </Typography.Text>
          {(draft.articles ?? []).length > 0 ? (
            <div style={{ marginTop: 4 }}>
              <Typography.Text type="secondary">Использованы статьи: </Typography.Text>
              {(draft.articles ?? []).map((article) => article.title).join('; ')}
            </div>
          ) : null}
        </div>
      ) : null}
      <Input.TextArea
        rows={draft ? 8 : 3}
        value={body}
        aria-label="Сообщение"
        onChange={(event) => setBody(event.target.value)}
        placeholder="Сообщение"
      />
      {staff ? (
        <div style={{ margin: '8px 0' }}>
          <Switch checked={internal} disabled={draft !== null} onChange={setInternal} />{' '}
          {internal ? 'Внутренний' : 'Публичный'}
        </div>
      ) : null}
      <Space wrap>
        <Button htmlType="submit" disabled={body.trim().length === 0} loading={send.isPending}>
          Отправить
        </Button>
        {draft ? (
          <Button danger loading={discard.isPending} onClick={() => discard.mutate()}>
            Отбросить
          </Button>
        ) : canDraft ? (
          <Button loading={generate.isPending} onClick={() => generate.mutate()}>
            Сгенерировать ответ
          </Button>
        ) : null}
      </Space>
    </Form>
  )
}
