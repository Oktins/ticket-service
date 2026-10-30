import type { MessageInstance } from 'antd/es/message/interface'

import { ApiError } from '../api/types'

let messages: MessageInstance | null = null

export function bindMessage(api: MessageInstance) {
  messages = api
}

export function notifyError(error: unknown) {
  if (!messages) {
    return
  }
  if (!(error instanceof ApiError)) {
    messages.error('Сервис временно недоступен')
    return
  }
  if (error.status === 0 || error.status >= 500) {
    messages.error(error.traceId ? `${error.detail}. Код: ${error.traceId}` : error.detail)
    return
  }
  if (error.code === 'OPTIMISTIC_LOCK') {
    messages.warning('Обращение изменено другим пользователем')
    return
  }
  messages.error(error.detail)
}

export function notifySuccess(text: string) {
  messages?.success(text)
}
