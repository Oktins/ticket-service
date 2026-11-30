import {
  BarChartOutlined,
  CalendarOutlined,
  DashboardOutlined,
  FolderOutlined,
  LogoutOutlined,
  PlusOutlined,
  SettingOutlined,
  TeamOutlined,
  UnorderedListOutlined,
  UserOutlined,
} from '@ant-design/icons'
import { Layout, Menu, Tag, Typography } from 'antd'
import { useMemo, type ReactNode } from 'react'
import { Outlet, useLocation, useNavigate } from 'react-router'

import { api } from '../../api/client'
import { useSession } from '../../api/session'
import type { Role } from '../../api/types'
import { NotificationBell } from '../../features/notifications/NotificationBell'
import { roleLabel } from '../../lib/labels'
import { queryClient } from '../queryClient'

const { Sider, Header, Content } = Layout

type Item = { key: string; label: string; icon: ReactNode; roles: Role[] }

const items: Item[] = [
  {
    key: '/dashboard',
    label: 'Дашборд SLA',
    icon: <DashboardOutlined />,
    roles: ['SUPERVISOR', 'ADMIN'],
  },
  { key: '/reports', label: 'Отчёты', icon: <BarChartOutlined />, roles: ['SUPERVISOR', 'ADMIN'] },
  {
    key: '/kb',
    label: 'База знаний',
    icon: <FolderOutlined />,
    roles: ['CLIENT', 'AGENT', 'SUPERVISOR', 'ADMIN'],
  },
  { key: '/tickets', label: 'Мои обращения', icon: <UnorderedListOutlined />, roles: ['CLIENT'] },
  { key: '/tickets/new', label: 'Новое обращение', icon: <PlusOutlined />, roles: ['CLIENT'] },
  { key: '/queue', label: 'Очередь', icon: <UnorderedListOutlined />, roles: ['AGENT'] },
  { key: '/queue', label: 'Все обращения', icon: <UnorderedListOutlined />, roles: ['SUPERVISOR'] },
  { key: '/queue', label: 'Обращения', icon: <UnorderedListOutlined />, roles: ['ADMIN'] },
  { key: '/admin/users', label: 'Пользователи', icon: <UserOutlined />, roles: ['ADMIN'] },
  { key: '/admin/groups', label: 'Группы', icon: <TeamOutlined />, roles: ['ADMIN'] },
  { key: '/admin/categories', label: 'Категории', icon: <FolderOutlined />, roles: ['ADMIN'] },
  { key: '/admin/sla', label: 'SLA-политики', icon: <UnorderedListOutlined />, roles: ['ADMIN'] },
  { key: '/admin/calendar', label: 'Календарь', icon: <CalendarOutlined />, roles: ['ADMIN'] },
  { key: '/admin/settings', label: 'Настройки', icon: <SettingOutlined />, roles: ['ADMIN'] },
]

export function AppLayout() {
  const user = useSession((state) => state.user)
  const clear = useSession((state) => state.clear)
  const navigate = useNavigate()
  const location = useLocation()
  const role = user?.role
  const menu = useMemo(
    () =>
      items
        .filter((item) => role && item.roles.includes(role))
        .map((item) => ({ key: item.key, icon: item.icon, label: item.label })),
    [role],
  )

  async function logout() {
    try {
      await api<void>('/auth/logout', { method: 'POST' })
    } finally {
      clear()
      queryClient.clear()
      navigate('/login', { replace: true })
    }
  }

  return (
    <Layout style={{ minHeight: '100vh' }}>
      <Sider breakpoint="lg" collapsedWidth={0} theme="light" width={240}>
        <Typography.Title level={4} style={{ margin: '16px 20px' }}>
          TicketFlow
        </Typography.Title>
        <Menu
          mode="inline"
          selectedKeys={[location.pathname]}
          items={menu}
          onClick={({ key }) => navigate(key)}
        />
      </Sider>
      <Layout>
        <Header
          style={{
            background: '#fff',
            display: 'flex',
            justifyContent: 'flex-end',
            alignItems: 'center',
            gap: 12,
            paddingInline: 24,
          }}
        >
          <NotificationBell />
          <span>{user?.fullName}</span>
          {role ? <Tag>{roleLabel[role]}</Tag> : null}
          <Typography.Link onClick={() => void logout()}>
            <LogoutOutlined /> Выйти
          </Typography.Link>
        </Header>
        <Content style={{ margin: 24 }}>
          <Outlet />
        </Content>
      </Layout>
    </Layout>
  )
}
