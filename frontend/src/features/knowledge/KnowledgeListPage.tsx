import { useQuery } from '@tanstack/react-query'
import { Button, Card, Input, Pagination, Select, Space, Tag, Typography } from 'antd'
import { useEffect, useState } from 'react'
import { Link } from 'react-router'

import { api } from '../../api/client'
import { useSession } from '../../api/session'
import type { Category } from '../../api/types'
import { LoadState } from '../../components/LoadState'
import { formatDate } from '../../lib/format'
import { articleStatusLabel, type ArticleStatus, type KnowledgePage } from './knowledge'

const pageSize = 12

export function KnowledgeListPage() {
  const role = useSession((state) => state.user?.role)
  const [text, setText] = useState('')
  const [query, setQuery] = useState('')
  const [categoryId, setCategoryId] = useState<number>()
  const [status, setStatus] = useState<ArticleStatus>()
  const [page, setPage] = useState(1)
  const categories = useQuery({
    queryKey: ['categories'],
    queryFn: () => api<Category[]>('/categories'),
  })

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setQuery(text.trim())
      setPage(1)
    }, 400)
    return () => window.clearTimeout(timer)
  }, [text])

  const articles = useQuery({
    queryKey: ['kb', 'list', query, categoryId, status, page],
    queryFn: () =>
      api<KnowledgePage>('/kb/articles', {
        query: { q: query, categoryId, status, page: page - 1, size: pageSize },
      }),
  })
  const rows = articles.data?.content ?? []

  return (
    <Space orientation="vertical" size="large" style={{ width: '100%' }}>
      <Typography.Title level={3} style={{ margin: 0 }}>
        База знаний
      </Typography.Title>
      <Space wrap>
        <Input.Search
          aria-label="Поиск статей"
          placeholder="Поиск статей"
          value={text}
          onChange={(event) => setText(event.target.value)}
          allowClear
        />
        <Select<number>
          aria-label="Категория"
          placeholder="Все категории"
          value={categoryId}
          allowClear
          onChange={(value) => {
            setCategoryId(value)
            setPage(1)
          }}
          options={(categories.data ?? []).flatMap(({ id, name }) =>
            id == null ? [] : [{ value: id, label: name }],
          )}
          style={{ minWidth: 200 }}
        />
        {role !== 'CLIENT' ? (
          <Select<ArticleStatus>
            aria-label="Статус статьи"
            placeholder="Все статусы"
            value={status}
            allowClear
            onChange={(value) => {
              setStatus(value)
              setPage(1)
            }}
            options={Object.entries(articleStatusLabel).map(([value, label]) => ({ value, label }))}
            style={{ minWidth: 160 }}
          />
        ) : null}
        {role === 'AGENT' || role === 'SUPERVISOR' ? (
          <Link to="/kb/new">
            <Button type="primary">Новая статья</Button>
          </Link>
        ) : null}
      </Space>
      <LoadState
        isLoading={articles.isPending}
        isError={articles.isError}
        isEmpty={!rows.length}
        emptyText="Статьи не найдены"
        onRetry={() => void articles.refetch()}
      >
        <div className="knowledge-grid">
          {rows.map((article) => (
            <Card
              key={article.id}
              size="small"
              title={<Link to={`/kb/${article.id}`}>{article.title}</Link>}
            >
              <Space wrap size="small">
                {article.categoryName ? <Tag>{article.categoryName}</Tag> : null}
                {role !== 'CLIENT' ? <Tag>{articleStatusLabel[article.status]}</Tag> : null}
                <Typography.Text type="secondary">{formatDate(article.updatedAt)}</Typography.Text>
              </Space>
              <Typography.Paragraph ellipsis={{ rows: 3 }} style={{ margin: '8px 0 0' }}>
                {article.excerpt}
              </Typography.Paragraph>
            </Card>
          ))}
        </div>
        <Pagination
          current={page}
          pageSize={pageSize}
          total={articles.data?.totalElements ?? 0}
          onChange={setPage}
          showSizeChanger={false}
          hideOnSinglePage
          style={{ marginTop: 16 }}
        />
      </LoadState>
    </Space>
  )
}
