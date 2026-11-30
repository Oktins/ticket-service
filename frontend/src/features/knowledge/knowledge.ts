export type ArticleStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'

export const articleStatusLabel: Record<ArticleStatus, string> = {
  DRAFT: 'Черновик',
  PUBLISHED: 'Опубликована',
  ARCHIVED: 'Архив',
}

export type ArticleFields = { title: string; content: string; categoryId?: number | null }

export type KnowledgeArticle = ArticleFields & {
  id: number
  categoryName?: string
  authorId: number
  authorName: string
  status: ArticleStatus
  publishedAt?: string
  updatedAt: string
}

export type KnowledgePage = {
  content: Array<Omit<KnowledgeArticle, 'content'> & { excerpt: string }>
  totalElements: number
}
