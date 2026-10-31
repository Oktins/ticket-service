import { Alert, Button, Empty, Skeleton } from 'antd'
import type { ReactNode } from 'react'

export function LoadState({
  isLoading,
  isError,
  isEmpty,
  emptyText,
  errorText,
  onRetry,
  children,
}: {
  isLoading: boolean
  isError: boolean
  isEmpty?: boolean
  emptyText: string
  errorText?: string
  onRetry: () => void
  children: ReactNode
}) {
  if (isLoading) {
    return <Skeleton active />
  }
  if (isError) {
    return (
      <Alert
        type="error"
        showIcon
        title={errorText ?? 'Не удалось загрузить данные'}
        action={
          <Button size="small" onClick={onRetry}>
            Повторить
          </Button>
        }
      />
    )
  }
  if (isEmpty) {
    return <Empty description={emptyText} />
  }
  return children
}
