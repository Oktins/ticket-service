import { z } from 'zod'

const email = z
  .string()
  .trim()
  .min(1, 'Укажите e-mail')
  .max(255, 'E-mail не длиннее 255 символов')
  .email('Некорректный e-mail')

const password = z
  .string()
  .min(8, 'Пароль должен содержать от 8 до 64 символов, минимум одну букву и одну цифру')
  .max(64, 'Пароль должен содержать от 8 до 64 символов, минимум одну букву и одну цифру')
  .regex(/\p{L}/u, 'Пароль должен содержать от 8 до 64 символов, минимум одну букву и одну цифру')
  .regex(/\d/, 'Пароль должен содержать от 8 до 64 символов, минимум одну букву и одну цифру')

const fullName = z
  .string()
  .trim()
  .min(2, 'ФИО должно содержать от 2 до 150 символов')
  .max(150, 'ФИО должно содержать от 2 до 150 символов')

export const loginSchema = z.object({
  email,
  password: z.string().min(1, 'Укажите пароль'),
})

export const registerSchema = z
  .object({
    fullName,
    email,
    phone: z.string().trim().max(30, 'Телефон не длиннее 30 символов'),
    password,
    confirm: z.string().min(1, 'Повторите пароль'),
  })
  .refine((value) => value.password === value.confirm, {
    message: 'Пароли не совпадают',
    path: ['confirm'],
  })

export const createTicketSchema = z.object({
  subject: z
    .string()
    .trim()
    .min(5, 'Тема от 5 до 200 символов')
    .max(200, 'Тема от 5 до 200 символов'),
  description: z
    .string()
    .trim()
    .min(10, 'Описание от 10 до 5000 символов')
    .max(5000, 'Описание от 10 до 5000 символов'),
  categoryId: z.string(),
})

export const employeeSchema = z.object({
  fullName,
  email,
  password,
  role: z.enum(['AGENT', 'SUPERVISOR', 'ADMIN'], { message: 'Выберите роль' }),
})

export type LoginValues = z.infer<typeof loginSchema>
export type RegisterValues = z.infer<typeof registerSchema>
export type CreateTicketValues = z.infer<typeof createTicketSchema>
export type EmployeeValues = z.infer<typeof employeeSchema>
