import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Button, Card, Form, Input, Select, Space, Typography } from 'antd'
import { Controller, useForm } from 'react-hook-form'
import { Link, useNavigate, useParams } from 'react-router'
import { z } from 'zod'

import { api } from '../../api/client'
import { useSession } from '../../api/session'
import type { Category } from '../../api/types'
import { LoadState } from '../../components/LoadState'
import { ForbiddenPage } from '../../app/pages/ForbiddenPage'
import { notifySuccess } from '../../lib/notify'
import type { ArticleFields, KnowledgeArticle } from './knowledge'

const schema = z.object({
  title: z.string().trim().min(5, 'Заголовок от 5 символов').max(200),
  content: z.string().trim().min(20, 'Текст от 20 символов').max(20_000),
  categoryId: z.number().nullable(),
})

export function KnowledgeEditorPage() {
  const { id } = useParams()
  const user = useSession((state) => state.user)
  const article = useQuery({
    queryKey: ['kb', 'article', id],
    queryFn: () => api<KnowledgeArticle>(`/kb/articles/${id}`),
    enabled: Boolean(id),
  })
  if (!id) return <Editor />
  const value = article.data
  const editable =
    value &&
    value.status !== 'ARCHIVED' &&
    (user?.role === 'SUPERVISOR' || (user?.id === value.authorId && value.status === 'DRAFT'))

  return (
    <LoadState
      isLoading={article.isPending}
      isError={article.isError}
      emptyText=""
      onRetry={() => void article.refetch()}
    >
      {editable ? <Editor key={id} initial={value} /> : <ForbiddenPage />}
    </LoadState>
  )
}

function Editor({ initial }: { initial?: KnowledgeArticle }) {
  const client = useQueryClient()
  const navigate = useNavigate()
  const form = useForm<z.infer<typeof schema>>({
    defaultValues: {
      title: initial?.title ?? '',
      content: initial?.content ?? '',
      categoryId: initial?.categoryId ?? null,
    },
  })
  const categories = useQuery({
    queryKey: ['categories'],
    queryFn: () => api<Category[]>('/categories'),
  })
  const save = useMutation({
    mutationFn: (body: ArticleFields) =>
      api<KnowledgeArticle>(initial ? `/kb/articles/${initial.id}` : '/kb/articles', {
        method: initial ? 'PUT' : 'POST',
        body,
      }),
    onSuccess: (article) => {
      client.setQueryData(['kb', 'article', String(article.id)], article)
      void client.invalidateQueries({ queryKey: ['kb', 'list'] })
      notifySuccess(initial ? 'Статья обновлена' : 'Черновик создан')
      navigate(`/kb/${article.id}`)
    },
  })
  const { errors } = form.formState

  return (
    <Card style={{ maxWidth: 850 }}>
      <Typography.Title level={3} style={{ marginTop: 0 }}>
        {initial ? 'Редактирование статьи' : 'Новая статья'}
      </Typography.Title>
      <Form
        layout="vertical"
        onFinish={form.handleSubmit((values) => {
          form.clearErrors()
          const parsed = schema.safeParse(values)
          if (parsed.success) {
            save.mutate(parsed.data)
            return
          }
          for (const issue of parsed.error.issues) {
            const field = issue.path[0] as keyof z.infer<typeof schema>
            form.setError(field, { message: issue.message })
          }
        })}
      >
        <Form.Item
          label="Заголовок"
          validateStatus={errors.title ? 'error' : undefined}
          help={errors.title?.message}
        >
          <Controller
            name="title"
            control={form.control}
            render={({ field }) => <Input aria-label="Заголовок" maxLength={200} {...field} />}
          />
        </Form.Item>
        <Form.Item label="Категория">
          <Controller
            name="categoryId"
            control={form.control}
            render={({ field }) => (
              <Select<number>
                aria-label="Категория"
                value={field.value ?? undefined}
                allowClear
                onChange={(value) => field.onChange(value ?? null)}
                options={(categories.data ?? []).flatMap(({ id, name }) =>
                  id == null ? [] : [{ value: id, label: name }],
                )}
              />
            )}
          />
        </Form.Item>
        <Form.Item
          label="Текст статьи"
          validateStatus={errors.content ? 'error' : undefined}
          help={errors.content?.message}
        >
          <Controller
            name="content"
            control={form.control}
            render={({ field }) => (
              <Input.TextArea
                aria-label="Текст статьи"
                rows={10}
                maxLength={20_000}
                showCount
                {...field}
              />
            )}
          />
        </Form.Item>
        <Space>
          <Button type="primary" htmlType="submit" loading={save.isPending}>
            {initial ? 'Сохранить' : 'Сохранить черновик'}
          </Button>
          <Link to={initial ? `/kb/${initial.id}` : '/kb'}>Отмена</Link>
        </Space>
      </Form>
    </Card>
  )
}
