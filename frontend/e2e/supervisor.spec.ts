import { readFile } from 'node:fs/promises'
import { expect, test } from '@playwright/test'

import { ensureShots, login, shot } from './support'

test.beforeAll(ensureShots)

test('руководитель видит SLA, отчёты и выгружает CSV', async ({ page }) => {
  await login(page, 'supervisor@ticketflow.by')
  await expect(page).toHaveURL(/\/dashboard$/)
  await expect(page.getByRole('heading', { name: 'Дашборд SLA' })).toBeVisible()
  await expect(page.getByText('Нагрузка агентов', { exact: true })).toBeVisible()
  await expect(page.getByText('Нарушено', { exact: true })).toBeVisible()
  await expect(page.locator('.recharts-surface').first()).toBeVisible()
  await shot(page, '25-dashboard.png')
  await page.getByRole('menuitem', { name: 'Отчёты' }).click()

  const reports = [
    ['R1', 'Решено в срок по группам', '26-report-r1.png'],
    ['R2', 'Решённые обращения и оценка по агентам', '27-report-r2.png'],
    ['R3', 'Создано и решено по дням', '28-report-r3.png'],
    ['R4', 'Статусы подсказок', '29-report-r4.png'],
  ] as const
  for (const [code, chart, screenshot] of reports) {
    await page.getByRole('tab', { name: new RegExp(code) }).click()
    await expect(page.getByText(chart, { exact: true })).toBeVisible()
    await shot(page, screenshot)
  }

  await page.getByRole('tab', { name: /R1/ }).click()
  await expect(page.getByRole('columnheader', { name: 'Приоритет' })).toBeVisible()
  const downloadPromise = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Экспорт CSV' }).click()
  const download = await downloadPromise
  const bytes = await readFile(await download.path())
  expect(bytes.subarray(0, 3)).toEqual(Buffer.from([0xef, 0xbb, 0xbf]))
  expect(bytes.toString('utf8')).toMatch(/^\uFEFFГруппа;Приоритет;Решено;/)
  expect(download.suggestedFilename()).toMatch(/^R1_.*\.csv$/)

  await page.getByRole('menuitem', { name: 'Все обращения' }).click()
  await expect(page.getByRole('columnheader', { name: 'Номер' })).toBeVisible()
  await shot(page, '24-queue-sla.png')
})
