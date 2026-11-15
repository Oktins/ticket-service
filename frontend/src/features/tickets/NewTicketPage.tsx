import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Button, Card, Form, Input, Select } from 'antd'
import { Controller, useForm, useWatch } from 'react-hook-form'
import { useNavigate } from 'react-router'

import { api } from '../../api/client'
import type { Category, TicketDetails } from '../../api/types'
import { applyApiErrors, applyZodError } from '../../lib/formErrors'
import { notifySuccess } from '../../lib/notify'
import { createTicketSchema, type CreateTicketValues } from '../../lib/schemas'
import { queryClient } from '../../app/queryClient'

export function NewTicketPage() {
  const navigate = useNavigate()
  const form = useForm<CreateTicketValues>({
    defaultValues: { subject: '', description: '', categoryId: '' },
  })
  const categories = useQuery({
    queryKey: ['categories'],
    queryFn: () => api<Category[]>('/categories'),
  })
  const description = useWatch({ control: form.control, name: 'description' })
  const [categoryId, setCategoryId] = useState('')

  async function onSubmit(values: CreateTicketValues) {
    const parsed = createTicketSchema.safeParse(values)
    if (!parsed.success) {
      applyZodError(parsed.error, form.setError)
      return
    }
    try {
      const created = await api<TicketDetails>('/tickets', {
        method: 'POST',
        body: {
          subject: parsed.data.subject,
          description: parsed.data.description,
          categoryId: parsed.data.categoryId ? Number(parsed.data.categoryId) : null,
        },
      })
      await queryClient.invalidateQueries({ queryKey: ['tickets'] })
      notifySuccess(`Обращение ${created.ticket?.number ?? ''} создано`)
      navigate(`/tickets/${created.ticket?.id}`)
    } catch (error) {
      applyApiErrors(error, form.setError)
    }
  }

  return (
    <Card title="Новое обращение" style={{ maxWidth: 720 }}>
      <Form layout="vertical" onFinish={form.handleSubmit(onSubmit)}>
        <Form.Item
          label="Тема"
          validateStatus={form.formState.errors.subject ? 'error' : ''}
          help={form.formState.errors.subject?.message}
        >
          <Controller
            name="subject"
            control={form.control}
            render={({ field }) => <Input aria-label="Тема" {...field} />}
          />
        </Form.Item>
        <Form.Item
          label="Описание"
          validateStatus={form.formState.errors.description ? 'error' : ''}
          help={form.formState.errors.description?.message ?? `${description.length}/5000`}
        >
          <Controller
            name="description"
            control={form.control}
            render={({ field }) => (
              <Input.TextArea aria-label="Описание" rows={8} maxLength={5000} {...field} />
            )}
          />
        </Form.Item>
        <Form.Item label="Категория">
          <Select
            value={categoryId || undefined}
            aria-label="Категория"
            placeholder="Определить автоматически"
            allowClear
            options={(categories.data ?? []).map((category) => ({
              value: String(category.id),
              label: category.name,
            }))}
            onChange={(value) => {
              const next = value ?? ''
              setCategoryId(next)
              form.setValue('categoryId', next)
            }}
          />
        </Form.Item>
        <Button type="primary" htmlType="submit" loading={form.formState.isSubmitting}>
          Создать
        </Button>
      </Form>
    </Card>
  )
}
