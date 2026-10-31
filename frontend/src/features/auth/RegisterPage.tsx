import { Alert, Button, Card, Form, Input, Typography } from 'antd'
import { useState, type ReactNode } from 'react'
import { Controller, useForm } from 'react-hook-form'
import { Link, useNavigate } from 'react-router'

import { api } from '../../api/client'
import { useSession } from '../../api/session'
import { ApiError, type AuthResponse } from '../../api/types'
import { applyApiErrors, applyZodError } from '../../lib/formErrors'
import { homePath } from '../../lib/home'
import { registerSchema, type RegisterValues } from '../../lib/schemas'

export function RegisterPage() {
  const navigate = useNavigate()
  const setSession = useSession((state) => state.setSession)
  const [formError, setFormError] = useState<string | null>(null)
  const form = useForm<RegisterValues>({
    defaultValues: { fullName: '', email: '', phone: '', password: '', confirm: '' },
  })

  async function onSubmit(values: RegisterValues) {
    const parsed = registerSchema.safeParse(values)
    if (!parsed.success) {
      applyZodError(parsed.error, form.setError)
      return
    }
    setFormError(null)
    try {
      await api('/auth/register', {
        method: 'POST',
        body: {
          fullName: parsed.data.fullName,
          email: parsed.data.email,
          phone: parsed.data.phone || null,
          password: parsed.data.password,
        },
      })
      const auth = await api<AuthResponse>('/auth/login', {
        method: 'POST',
        body: { email: parsed.data.email, password: parsed.data.password },
      })
      setSession(auth)
      navigate(homePath(auth.user?.role), { replace: true })
    } catch (error) {
      applyApiErrors(error, form.setError)
      if (error instanceof ApiError) {
        setFormError(error.detail)
      }
    }
  }

  return (
    <Card title="Регистрация клиента" style={{ maxWidth: 480, margin: '8vh auto' }}>
      <Form layout="vertical" onFinish={form.handleSubmit(onSubmit)}>
        {formError ? (
          <Alert type="error" showIcon title={formError} style={{ marginBottom: 16 }} />
        ) : null}
        <Field label="ФИО" error={form.formState.errors.fullName?.message}>
          <Controller
            name="fullName"
            control={form.control}
            render={({ field }) => <Input aria-label="ФИО" {...field} />}
          />
        </Field>
        <Field label="E-mail" error={form.formState.errors.email?.message}>
          <Controller
            name="email"
            control={form.control}
            render={({ field }) => <Input aria-label="E-mail" autoComplete="username" {...field} />}
          />
        </Field>
        <Field label="Телефон" error={form.formState.errors.phone?.message}>
          <Controller
            name="phone"
            control={form.control}
            render={({ field }) => <Input {...field} />}
          />
        </Field>
        <Field label="Пароль" error={form.formState.errors.password?.message}>
          <Controller
            name="password"
            control={form.control}
            render={({ field }) => (
              <Input.Password aria-label="Пароль" autoComplete="new-password" {...field} />
            )}
          />
        </Field>
        <Field label="Повтор пароля" error={form.formState.errors.confirm?.message}>
          <Controller
            name="confirm"
            control={form.control}
            render={({ field }) => (
              <Input.Password aria-label="Повтор пароля" autoComplete="new-password" {...field} />
            )}
          />
        </Field>
        <Button type="primary" htmlType="submit" block loading={form.formState.isSubmitting}>
          Создать учётную запись
        </Button>
        <Typography.Paragraph style={{ marginTop: 16, marginBottom: 0 }}>
          Уже есть доступ? <Link to="/login">Войти</Link>
        </Typography.Paragraph>
      </Form>
    </Card>
  )
}

function Field({ label, error, children }: { label: string; error?: string; children: ReactNode }) {
  return (
    <Form.Item label={label} validateStatus={error ? 'error' : ''} help={error}>
      {children}
    </Form.Item>
  )
}
