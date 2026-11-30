import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Alert,
  Button,
  Card,
  Form,
  Modal,
  Progress,
  Select,
  Space,
  Spin,
  Tag,
  Typography,
} from 'antd'
import { useState } from 'react'

import { api } from '../../api/client'
import type { AiSuggestion, Category, Priority, TicketSummary } from '../../api/types'
import {
  priorities,
  priorityLabel,
  sentimentColor,
  sentimentLabel,
  suggestionStatusColor,
  suggestionStatusLabel,
} from '../../lib/labels'
import { notifySuccess } from '../../lib/notify'

type Decision = 'ACCEPT' | 'MODIFY' | 'REJECT'

/**
 * ИИ-панель карточки обращения: последняя классификация и решение сотрудника по ней (FR-18).
 * analysing — обращение только что создано и ещё не маршрутизировано.
 */
export function AiPanel({ ticket, analysing }: { ticket: TicketSummary; analysing: boolean }) {
  const client = useQueryClient()
  const [editing, setEditing] = useState(false)
  const suggestions = useQuery({
    queryKey: ['ai-suggestions', String(ticket.id)],
    queryFn: () => api<AiSuggestion[]>(`/tickets/${ticket.id}/ai-suggestions`),
    refetchInterval: (query) => {
      const hasClassification = query.state.data?.some((item) => item.type === 'CLASSIFICATION')
      const createdAt = ticket.createdAt ? Date.parse(ticket.createdAt) : 0
      return !hasClassification && Date.now() - createdAt < 2 * 60_000 ? 3000 : false
    },
  })
  const latest = (suggestions.data ?? []).find((item) => item.type === 'CLASSIFICATION')
  const decide = useMutation({
    mutationFn: (body: { decision: Decision; categoryId?: number; priority?: Priority }) =>
      api<AiSuggestion>(`/ai-suggestions/${latest?.id}/decision`, {
        method: 'POST',
        body: { ...body, version: ticket.version },
      }),
    onSuccess: async () => {
      setEditing(false)
      notifySuccess('Решение сохранено')
      await client.invalidateQueries({ queryKey: ['ai-suggestions', String(ticket.id)] })
      await client.invalidateQueries({ queryKey: ['ticket', String(ticket.id)] })
      await client.invalidateQueries({ queryKey: ['tickets'] })
    },
  })

  let body
  if (suggestions.isLoading) {
    body = <Spin />
  } else if (!latest) {
    body = analysing ? (
      <Space>
        <Spin size="small" />
        <span>Ассистент анализирует обращение…</span>
      </Space>
    ) : (
      <Typography.Text type="secondary">ИИ-анализа по этому обращению нет.</Typography.Text>
    )
  } else if (latest.status === 'FAILED') {
    body = (
      <>
        <Tag color={suggestionStatusColor.FAILED}>{suggestionStatusLabel.FAILED}</Tag>
        <Alert
          type="warning"
          showIcon
          style={{ marginTop: 12 }}
          title="ИИ не смог классифицировать обращение, укажите категорию вручную"
        />
      </>
    )
  } else {
    const status = latest.status ?? 'PENDING'
    const open = status === 'PENDING' || status === 'APPLIED'
    const percent = Math.round((latest.confidence ?? 0) * 100)
    body = (
      <>
        <Tag color={suggestionStatusColor[status]}>{suggestionStatusLabel[status]}</Tag>
        <Typography.Paragraph style={{ marginTop: 12 }}>
          <Typography.Text type="secondary">Резюме</Typography.Text>
          <br />
          {latest.summary || '—'}
        </Typography.Paragraph>
        <Typography.Paragraph>
          <Typography.Text type="secondary">Тональность</Typography.Text>
          <br />
          {latest.sentiment ? (
            <Tag color={sentimentColor[latest.sentiment]}>{sentimentLabel[latest.sentiment]}</Tag>
          ) : (
            '—'
          )}
        </Typography.Paragraph>
        <Typography.Paragraph>
          <Typography.Text type="secondary">Предложенная категория</Typography.Text>
          <br />
          {latest.suggestedCategoryName || '—'}
        </Typography.Paragraph>
        <Typography.Paragraph>
          <Typography.Text type="secondary">Предложенный приоритет</Typography.Text>
          <br />
          {latest.suggestedPriority ? priorityLabel[latest.suggestedPriority] : '—'}
        </Typography.Paragraph>
        <Typography.Text type="secondary">Уверенность</Typography.Text>
        <Progress percent={percent} size="small" aria-label="Уверенность ИИ" />
        <Typography.Paragraph type="secondary" style={{ marginTop: 8 }}>
          {[latest.provider, latest.model].filter(Boolean).join(' · ')}
        </Typography.Paragraph>
        {open ? (
          <Space wrap>
            <Button
              type="primary"
              size="small"
              loading={decide.isPending}
              onClick={() => decide.mutate({ decision: 'ACCEPT' })}
            >
              Принять
            </Button>
            <Button size="small" onClick={() => setEditing(true)}>
              Изменить
            </Button>
            <Button
              size="small"
              danger
              loading={decide.isPending}
              onClick={() => decide.mutate({ decision: 'REJECT' })}
            >
              Отклонить
            </Button>
          </Space>
        ) : null}
      </>
    )
  }

  return (
    <Card size="small" title="ИИ-ассистент">
      {body}
      {latest ? (
        <Modal
          title="Изменить классификацию"
          open={editing}
          onCancel={() => setEditing(false)}
          footer={null}
          destroyOnHidden
        >
          <ModifyForm
            suggestion={latest}
            pending={decide.isPending}
            onSubmit={(categoryId, priority) =>
              decide.mutate({ decision: 'MODIFY', categoryId, priority })
            }
          />
        </Modal>
      ) : null}
    </Card>
  )
}

function ModifyForm({
  suggestion,
  pending,
  onSubmit,
}: {
  suggestion: AiSuggestion
  pending: boolean
  onSubmit: (categoryId?: number, priority?: Priority) => void
}) {
  const [categoryId, setCategoryId] = useState<number | undefined>(suggestion.suggestedCategoryId)
  const [priority, setPriority] = useState<Priority | undefined>(suggestion.suggestedPriority)
  const categories = useQuery({
    queryKey: ['categories'],
    queryFn: () => api<Category[]>('/categories'),
  })
  return (
    <Form layout="vertical" onFinish={() => onSubmit(categoryId, priority)}>
      <Form.Item label="Категория">
        <Select
          aria-label="Категория"
          value={categoryId}
          options={(categories.data ?? []).map((item) => ({ value: item.id, label: item.name }))}
          onChange={setCategoryId}
        />
      </Form.Item>
      <Form.Item label="Приоритет">
        <Select
          aria-label="Приоритет"
          value={priority}
          options={priorities.map((item) => ({ value: item, label: priorityLabel[item] }))}
          onChange={setPriority}
        />
      </Form.Item>
      <Button
        type="primary"
        htmlType="submit"
        loading={pending}
        disabled={categoryId == null && priority == null}
      >
        Сохранить
      </Button>
    </Form>
  )
}
