import { expect, test } from '@playwright/test'

import { ensureShots, login, logout, shot } from './support'

test.beforeAll(ensureShots)

test('агент готовит статью, руководитель публикует, клиент находит её поиском', async ({
  page,
}) => {
  const title = `Инструкция для локального архива ${Date.now().toString(36)}`
  const content =
    'Скачайте архив в личном кабинете. Проверьте наличие файлов и откройте нужный документ.'
  await login(page, 'client2@ticketflow.by')
  await page.getByRole('menuitem', { name: 'База знаний' }).click()
  await expect(page.getByRole('heading', { name: 'База знаний' })).toBeVisible()
  await expect(page.locator('.knowledge-grid').getByRole('link').first()).toBeVisible()
  await shot(page, '22-kb-list.png')
  await logout(page)

  await login(page, 'agent1@ticketflow.by')
  await page.getByRole('menuitem', { name: 'База знаний' }).click()
  await page.getByRole('link', { name: 'Новая статья' }).click()
  await page.getByRole('textbox', { name: 'Заголовок' }).fill(title)
  await page.getByRole('textbox', { name: 'Текст статьи' }).fill(content)
  await page.getByRole('button', { name: 'Сохранить черновик' }).click()
  await expect(page.getByRole('heading', { name: title })).toBeVisible()
  const path = new URL(page.url()).pathname
  await page.getByRole('link', { name: 'Редактировать' }).click()
  await expect(page.getByRole('textbox', { name: 'Заголовок' })).toHaveValue(title)
  await shot(page, '23-kb-edit.png')
  await logout(page)

  await login(page, 'supervisor@ticketflow.by')
  await page.goto(path)
  await page.getByRole('button', { name: 'Опубликовать', exact: true }).click()
  await page.getByRole('button', { name: 'Подтвердить', exact: true }).click()
  await expect(page.getByText('Опубликована', { exact: true })).toBeVisible()
  await logout(page)

  await login(page, 'client2@ticketflow.by')
  await page.getByRole('menuitem', { name: 'База знаний' }).click()
  await page.getByPlaceholder('Поиск статей').fill(title)
  await page.getByRole('link', { name: title }).click()
  await expect(page.getByText(content, { exact: true })).toBeVisible()
})
