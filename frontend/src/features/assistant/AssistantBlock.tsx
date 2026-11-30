import { useMutation } from '@tanstack/react-query'
import { Alert, Button, Card, Input, Result, Space, Typography } from 'antd'
import { useState } from 'react'
import { Link } from 'react-router'

import { api } from '../../api/client'
import { ApiError, type AskResponse } from '../../api/types'

/**
 * Ассистент клиента на странице «Новое обращение» (UC-02): ответ по базе знаний до создания обращения.
 * onNotHelped получает вопрос и номер ответа, чтобы предзаполнить форму обращения.
 */
export function AssistantBlock({
  onNotHelped,
}: {
  onNotHelped: (question: string, suggestionId: number) => void
}) {
  const [question, setQuestion] = useState('')
  const [asked, setAsked] = useState('')
  const [outcome, setOutcome] = useState<'helped' | 'not-helped' | null>(null)
  const ask = useMutation({
    meta: { silent: true },
    mutationFn: (text: string) =>
      api<AskResponse>('/assistant/ask', { method: 'POST', body: { question: text } }),
    onMutate: (text) => {
      setAsked(text)
      setOutcome(null)
    },
  })
  const feedback = useMutation({
    meta: { silent: true },
    mutationFn: (helpful: boolean) =>
      api(`/assistant/answers/${ask.data?.suggestionId}/feedback`, {
        method: 'POST',
        body: { helpful },
      }),
  })
  const text = question.trim()
  const answer = ask.data

  function rate(helpful: boolean) {
    // Оценка не должна мешать клиенту: при ошибке отправки сценарий продолжается.
    feedback.mutate(helpful, {
      onSettled: () => {
        setOutcome(helpful ? 'helped' : 'not-helped')
        if (!helpful && answer?.suggestionId) {
          onNotHelped(asked, answer.suggestionId)
        }
      },
    })
  }

  return (
    <Card title="Спросите ассистента" style={{ maxWidth: 720, marginBottom: 24 }}>
      <Typography.Paragraph type="secondary">
        Опишите вопрос — ассистент поищет ответ в базе знаний. Если не поможет, создайте обращение.
      </Typography.Paragraph>
      <Input.TextArea
        aria-label="Вопрос ассистенту"
        rows={3}
        maxLength={2000}
        value={question}
        placeholder="Например: не могу войти, забыл пароль"
        onChange={(event) => setQuestion(event.target.value)}
      />
      <Button
        type="primary"
        style={{ marginTop: 12 }}
        disabled={text.length < 10 || feedback.isPending}
        loading={ask.isPending}
        onClick={() => ask.mutate(text)}
      >
        Спросить
      </Button>
      {text.length > 0 && text.length < 10 ? (
        <Typography.Text type="secondary" style={{ marginLeft: 12 }}>
          Вопрос от 10 символов
        </Typography.Text>
      ) : null}
      {ask.isError ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginTop: 16 }}
          title={
            ask.error instanceof ApiError && ask.error.status === 503
              ? 'ИИ-ассистент недоступен, создайте обращение'
              : ask.error instanceof ApiError
                ? ask.error.detail
                : 'Не удалось получить ответ'
          }
        />
      ) : null}
      {answer && !ask.isPending ? (
        <div style={{ marginTop: 16 }}>
          <Typography.Title level={5}>Ответ ассистента</Typography.Title>
          <Typography.Paragraph style={{ whiteSpace: 'pre-wrap' }}>
            {answer.answer}
          </Typography.Paragraph>
          {(answer.articles ?? []).length > 0 ? (
            <>
              <Typography.Text strong>Статьи базы знаний</Typography.Text>
              <ul className="content-list">
                {answer.articles?.map((article) => (
                  <li key={article.id}>
                    <Typography.Text strong>{article.title}</Typography.Text>
                    <div>{article.excerpt}</div>
                  </li>
                ))}
              </ul>
            </>
          ) : null}
          {outcome === 'helped' ? (
            <Result
              status="success"
              title="Рады, что помогло!"
              extra={<Link to="/tickets">Мои обращения</Link>}
            />
          ) : outcome === 'not-helped' ? (
            <Alert
              type="info"
              showIcon
              style={{ marginTop: 12 }}
              title="Форма ниже заполнена вашим вопросом. Проверьте её и создайте обращение."
            />
          ) : (
            <Space style={{ marginTop: 12 }} wrap>
              <Button loading={feedback.isPending} onClick={() => rate(true)}>
                Помогло
              </Button>
              <Button type="primary" loading={feedback.isPending} onClick={() => rate(false)}>
                Не помогло — создать обращение
              </Button>
            </Space>
          )}
        </div>
      ) : null}
    </Card>
  )
}
