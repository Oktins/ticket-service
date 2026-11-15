import { expect, test, type Page, type Request } from '@playwright/test'

import { createTicket, login, logout, waitRouted } from './support'

test('клиент не входит в администрирование и чужое обращение', async ({ page }) => {
  const subject = `E2E ${Date.now()} чужое`
  await login(page, 'client2@ticketflow.by')
  await createTicket(page, subject)
  const foreign = page.url()
  // Обращение отменяется, чтобы повторные прогоны не копили нагрузку на агентах.
  await waitRouted(page)
  await page.getByRole('button', { name: 'Отменить обращение' }).click()
  const cancel = page.getByRole('dialog')
  await cancel
    .getByRole('textbox', { name: 'Комментарий или причина' })
    .fill('Создано сквозным тестом')
  await cancel.getByRole('button', { name: 'Подтвердить' }).click()
  await expect(page.getByText('Отменено').first()).toBeVisible()
  await logout(page)

  await login(page, 'client1@ticketflow.by')
  await page.goto('/admin/users')
  await expect(page.getByText('Нет доступа')).toBeVisible()
  await page.goto(foreign)
  await expect(page.getByRole('main').getByText('Обращение не найдено')).toBeVisible()
})

test('просроченный access-токен в двух вкладках не завершает сессию', async ({ page, context }) => {
  await login(page, 'client1@ticketflow.by')
  await page.goto('/tickets')
  await expect(page.getByRole('columnheader', { name: 'Номер' })).toBeVisible()
  const second = await context.newPage()
  await second.goto('/tickets')
  await expect(second.getByRole('columnheader', { name: 'Номер' })).toBeVisible()

  // Журнал запросов /auth/refresh: при сериализации через Web Locks
  // следующий запрос начинается только после завершения предыдущего.
  const log: string[] = []
  const statuses: number[] = []
  const isRefresh = (request: Request) => new URL(request.url()).pathname === '/api/v1/auth/refresh'
  context.on('request', (request) => {
    if (isRefresh(request)) {
      log.push('start')
    }
  })
  context.on('requestfinished', (request) => {
    if (isRefresh(request)) {
      log.push('end')
    }
  })
  context.on('response', (response) => {
    if (isRefresh(response.request())) {
      statuses.push(response.status())
    }
  })

  // Просроченный access-токен: первый запрос списка в каждой вкладке получает 401.
  await expireOnce(page)
  await expireOnce(second)

  await Promise.all([reloadList(page), reloadList(second)])

  await expect(page).toHaveURL(/\/tickets/)
  await expect(second).toHaveURL(/\/tickets/)
  expect(statuses).toEqual([200, 200])
  expect(log).toEqual(['start', 'end', 'start', 'end'])
})

async function expireOnce(page: Page) {
  await page.route(
    (url) => url.pathname === '/api/v1/tickets',
    (route) =>
      route.fulfill({
        status: 401,
        contentType: 'application/problem+json',
        body: JSON.stringify({ status: 401, code: 'UNAUTHORIZED', title: 'Unauthorized' }),
      }),
    { times: 1 },
  )
}

/** Смена сортировки заставляет вкладку заново запросить список. */
async function reloadList(page: Page) {
  const retried = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/tickets' && response.status() === 200,
  )
  await page.getByRole('columnheader', { name: 'Номер' }).click()
  await retried
  await expect(page.getByRole('columnheader', { name: 'Номер' })).toBeVisible()
}
