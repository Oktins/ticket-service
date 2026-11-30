import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Button, Card, Popconfirm, Space, Tag, Typography } from 'antd'
import { Link, useParams } from 'react-router'

import { api } from '../../api/client'
import { useSession } from '../../api/session'
import { ApiError } from '../../api/types'
import { LoadState } from '../../components/LoadState'
import { formatDateTime } from '../../lib/format'
import { notifySuccess } from '../../lib/notify'
import { articleStatusLabel, type KnowledgeArticle } from './knowledge'

export function KnowledgeArticlePage() {
  const { id } = useParams()
  const user = useSession((state) => state.user)
  const client = useQueryClient()
  const query = useQuery({
    queryKey: ['kb', 'article', id],
    queryFn: () => api<KnowledgeArticle>(`/kb/articles/${id}`),
  })
  const moderate = useMutation({
    mutationFn: (action: 'publish' | 'archive') =>
      api<KnowledgeArticle>(`/kb/articles/${id}/${action}`, { method: 'POST' }),
    onSuccess: (article, action) => {
      client.setQueryData(['kb', 'article', id], article)
      void client.invalidateQueries({ queryKey: ['kb', 'list'] })
      notifySuccess(action === 'publish' ? 'Статья опубликована' : 'Статья в архиве')
    },
  })
  const article = query.data
  const supervisor = user?.role === 'SUPERVISOR'
  const editable =
    article &&
    article.status !== 'ARCHIVED' &&
    (supervisor ||
      (user?.role === 'AGENT' && user.id === article.authorId && article.status === 'DRAFT'))

  return (
    <Space orientation="vertical" size="large" style={{ width: '100%', maxWidth: 960 }}>
      <Link to="/kb">К списку статей</Link>
      <LoadState
        isLoading={query.isPending}
        isError={query.isError}
        emptyText=""
        errorText={query.error instanceof ApiError ? query.error.detail : undefined}
        onRetry={() => void query.refetch()}
      >
        {article ? (
          <Card>
            <Typography.Title level={3} style={{ marginTop: 0 }}>
              {article.title}
            </Typography.Title>
            <Space wrap>
              {article.categoryName ? <Tag>{article.categoryName}</Tag> : null}
              {user?.role !== 'CLIENT' ? <Tag>{articleStatusLabel[article.status]}</Tag> : null}
              <Typography.Text type="secondary">
                {article.authorName} · {formatDateTime(article.updatedAt)}
              </Typography.Text>
            </Space>
            <Typography.Paragraph
              style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere', marginTop: 16 }}
            >
              {article.content}
            </Typography.Paragraph>
            <Space wrap>
              {editable ? (
                <Link to={`/kb/${id}/edit`}>
                  <Button>Редактировать</Button>
                </Link>
              ) : null}
              {supervisor && article.status === 'DRAFT' ? (
                <Popconfirm
                  title="Опубликовать статью?"
                  okText="Подтвердить"
                  onConfirm={() => moderate.mutateAsync('publish')}
                >
                  <Button type="primary" loading={moderate.isPending}>
                    Опубликовать
                  </Button>
                </Popconfirm>
              ) : null}
              {supervisor && article.status !== 'ARCHIVED' ? (
                <Popconfirm
                  title="Перенести статью в архив?"
                  onConfirm={() => moderate.mutateAsync('archive')}
                >
                  <Button danger loading={moderate.isPending}>
                    В архив
                  </Button>
                </Popconfirm>
              ) : null}
            </Space>
          </Card>
        ) : null}
      </LoadState>
    </Space>
  )
}
