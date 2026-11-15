import { mkdir } from 'node:fs/promises'
import path from 'node:path'

import { expect, type Locator, type Page } from '@playwright/test'

export const password = 'Demo1234!'
export const shots = path.resolve(process.cwd(), '../docs/screenshots')

/** Демо-агенты (DemoDataSeeder): ФИО → e-mail. По ФИО исполнителя тест узнаёт, под кем продолжать. */
export const agents: Record<string, string> = {
  'Алексей Морозов': 'agent1@ticketflow.by',
  'Марина Ковалёва': 'agent2@ticketflow.by',
  'Игорь Савицкий': 'agent3@ticketflow.by',
  'Ольга Петрова': 'agent4@ticketflow.by',
  'Павел Гринь': 'agent5@ticketflow.by',
}

/** Агенты группы «Первая линия», куда ведёт категория «Доступ и учётные записи». */
export const firstLine = ['Алексей Морозов', 'Павел Гринь']

export async function ensureShots() {
  await mkdir(shots, { recursive: true })
}

/** Снимок экрана; незавершённые CSS-анимации доводятся до конечного состояния. */
export async function shot(page: Page, name: string) {
  await page.screenshot({ path: path.join(shots, name), fullPage: true, animations: 'disabled' })
}

export async function login(page: Page, email: string) {
  await page.goto('/login')
  await page.getByRole('textbox', { name: 'E-mail' }).fill(email)
  await page.getByRole('textbox', { name: 'Пароль' }).fill(password)
  await page.getByRole('button', { name: 'Войти' }).click()
  await expect(page).not.toHaveURL(/\/login/)
}

export async function logout(page: Page) {
  await page.getByText('Выйти').click()
  await expect(page).toHaveURL(/\/login/)
}

export async function createTicket(page: Page, subject: string) {
  await page.getByRole('menuitem', { name: 'Новое обращение' }).click()
  await page.getByRole('textbox', { name: 'Тема' }).fill(subject)
  await page
    .getByRole('textbox', { name: 'Описание' })
    .fill('Сквозной сценарий: нет доступа к общей папке проекта после смены пароля.')
  await page.getByRole('combobox', { name: 'Категория' }).click()
  await page.getByText('Доступ и учётные записи', { exact: true }).click()
  await page.getByRole('button', { name: 'Создать' }).click()
  await expect(page.getByRole('heading', { name: new RegExp(subject) })).toBeVisible()
}

/**
 * Ждёт до 20 с, пока автоматическая маршрутизация назначит исполнителя, и возвращает его ФИО.
 * Карточка сама не обновляется, поэтому страница перезагружается до появления исполнителя.
 */
export async function waitRouted(page: Page): Promise<string> {
  const assignee = page
    .getByRole('row', { name: /Исполнитель/ })
    .getByRole('cell')
    .last()
  await expect(async () => {
    await page.reload()
    await expect(assignee).toHaveText(new RegExp(Object.keys(agents).join('|')), { timeout: 2_000 })
  }).toPass({ timeout: 20_000 })
  return (await assignee.innerText()).trim()
}

/** Вводит поисковый запрос и ждёт, пока он попадёт в адресную строку (после задержки ввода). */
export async function search(page: Page, subject: string) {
  await page.getByRole('searchbox', { name: 'Поиск' }).fill(subject)
  await expect(page).toHaveURL((url) => url.searchParams.get('q') === subject)
}

/** Ждёт, пока модальное окно закончит анимацию появления (перестанет менять размер). */
export async function settled(dialog: Locator) {
  await expect(dialog).toBeVisible()
  await dialog.hover()
  return dialog
}

export async function openFound(page: Page, subject: string) {
  await search(page, subject)
  const row = page.getByText(subject, { exact: true })
  await expect(row).toBeVisible()
  await row.click()
  await expect(page.getByRole('heading', { name: new RegExp(subject) })).toBeVisible()
}
