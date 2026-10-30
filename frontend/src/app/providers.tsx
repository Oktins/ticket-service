import { QueryClientProvider } from '@tanstack/react-query'
import { App as AntdApp, ConfigProvider, Spin } from 'antd'
import ruRU from 'antd/locale/ru_RU'
import { useEffect, useState } from 'react'
import { RouterProvider } from 'react-router'

import { restoreSession, setUnauthorizedHandler } from '../api/client'
import { bindMessage } from '../lib/notify'
import { queryClient } from './queryClient'
import { router } from './router'

export function Providers() {
  const [ready, setReady] = useState(false)

  useEffect(() => {
    setUnauthorizedHandler((next) => {
      void router.navigate(`/login?next=${encodeURIComponent(next)}`)
    })
    restoreSession()
      .catch(() => undefined)
      .finally(() => setReady(true))
  }, [])

  return (
    <ConfigProvider locale={ruRU} theme={{ token: { colorPrimary: '#1F6FEB' } }}>
      <AntdApp>
        <MessageBridge />
        <QueryClientProvider client={queryClient}>
          {ready ? (
            <RouterProvider router={router} />
          ) : (
            <div style={{ minHeight: '100vh', display: 'grid', placeItems: 'center' }}>
              <Spin size="large" tip="Проверяем сессию" />
            </div>
          )}
        </QueryClientProvider>
      </AntdApp>
    </ConfigProvider>
  )
}

function MessageBridge() {
  const { message } = AntdApp.useApp()
  useEffect(() => {
    bindMessage(message)
  }, [message])
  return null
}
