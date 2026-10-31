import { Alert, Button, Card, Form, Input, Typography } from 'antd'
import { useState } from 'react'
import { Controller, useForm } from 'react-hook-form'
import { Link, useNavigate, useSearchParams } from 'react-router'

import { api } from '../../api/client'
import { useSession } from '../../api/session'
import { ApiError, type AuthResponse } from '../../api/types'
import { applyApiErrors, applyZodError } from '../../lib/formErrors'
import { homePath } from '../../lib/home'
import { loginSchema, type LoginValues } from '../../lib/schemas'

export function LoginPage() {
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const setSession = useSession((state) => state.setSession)
  const [formError, setFormError] = useState<string | null>(null)
  const form = useForm<LoginValues>({ defaultValues: { email: '', password: '' } })

  async function onSubmit(values: LoginValues) {
    const parsed = loginSchema.safeParse(values)
    if (!parsed.success) {
      applyZodError(parsed.error, form.setError)
      return
    }
    setFormError(null)
    try {
      const auth = await api<AuthResponse>('/auth/login', { method: 'POST', body: parsed.data })
      setSession(auth)
      const next = params.get('next')
      navigate(next && next.startsWith('/') ? next : homePath(auth.user?.role), { replace: true })
    } catch (error) {
      applyApiErrors(error, form.setError)
      if (error instanceof ApiError && error.status === 401) {
        setFormError('Неверный e-mail или пароль')
      } else if (error instanceof ApiError && error.status === 429) {
        setFormError('Слишком много попыток, повторите позже')
      } else if (error instanceof ApiError) {
        setFormError(error.detail)
      }
    }
  }

  return (
    <Card title="Вход в TicketFlow" style={{ maxWidth: 420, margin: '12vh auto' }}>
      <Form layout="vertical" onFinish={form.handleSubmit(onSubmit)}>
        {formError ? (
          <Alert type="error" showIcon title={formError} style={{ marginBottom: 16 }} />
        ) : null}
        <Form.Item
          label="E-mail"
          validateStatus={form.formState.errors.email ? 'error' : ''}
          help={form.formState.errors.email?.message}
        >
          <Controller
            name="email"
            control={form.control}
            render={({ field }) => <Input aria-label="E-mail" autoComplete="username" {...field} />}
          />
        </Form.Item>
        <Form.Item
          label="Пароль"
          validateStatus={form.formState.errors.password ? 'error' : ''}
          help={form.formState.errors.password?.message}
        >
          <Controller
            name="password"
            control={form.control}
            render={({ field }) => (
              <Input.Password aria-label="Пароль" autoComplete="current-password" {...field} />
            )}
          />
        </Form.Item>
        <Button type="primary" htmlType="submit" block loading={form.formState.isSubmitting}>
          Войти
        </Button>
        <Typography.Paragraph style={{ marginTop: 16, marginBottom: 0 }}>
          Нет учётной записи? <Link to="/register">Зарегистрироваться</Link>
        </Typography.Paragraph>
      </Form>
    </Card>
  )
}
