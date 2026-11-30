import { expect, test } from '@playwright/test'

import {
  agents,
  createTicket,
  ensureShots,
  firstLine,
  login,
  logout,
  openFound,
  password,
  search,
  settled,
  shot,
  waitRouted,
} from './support'

test.beforeAll(ensureShots)

test('жизненный цикл обращения через nginx', async ({ page, context }) => {
  const stamp = Date.now().toString(36)
  const first = `E2E ${stamp} Не могу войти, забыл пароль`
  const second = `E2E ${stamp} переназначение`
  let assignee = ''
  let ticketNumber = ''
  let replyDraft = ''

  await test.step('гость видит вход и регистрацию', async () => {
    await page.goto('/login')
    await expect(page.getByRole('button', { name: 'Войти' })).toBeVisible()
    await shot(page, '01-login.png')
    await page.goto('/register')
    await expect(page.getByRole('button', { name: 'Создать учётную запись' })).toBeVisible()
    await shot(page, '02-register.png')
    await login(page, 'client1@ticketflow.by')
  })

  await test.step('клиент создаёт обращение, система назначает категорию и исполнителя', async () => {
    await page.getByRole('menuitem', { name: 'Мои обращения' }).click()
    await expect(page.getByRole('columnheader', { name: 'Номер' })).toBeVisible()
    await shot(page, '03-client-tickets.png')
    await page.getByRole('menuitem', { name: 'Новое обращение' }).click()
    await expect(page.getByRole('textbox', { name: 'Тема' })).toBeVisible()
    await shot(page, '04-new-ticket.png')
    await page.getByRole('textbox', { name: 'Вопрос ассистенту' }).fill(first)
    await page.getByRole('button', { name: 'Спросить' }).click()
    await expect(page.getByRole('heading', { name: 'Ответ ассистента' })).toBeVisible()
    await expect(page.getByText('Сброс пароля от учётной записи', { exact: true })).toBeVisible()
    await shot(page, '20-assistant.png')
    await page.getByRole('button', { name: 'Не помогло — создать обращение' }).click()
    await expect(page.getByRole('textbox', { name: 'Тема' })).toHaveValue(first)
    await expect(page.getByRole('textbox', { name: 'Описание' })).toHaveValue(first)
    await page.getByRole('button', { name: 'Создать', exact: true }).click()
    const heading = page.getByRole('heading', { name: new RegExp(first) })
    await expect(heading).toBeVisible()
    ticketNumber = (await heading.innerText()).split(' ')[0]
    await expect(page.getByRole('cell', { name: 'ИИ-ассистент', exact: true })).toBeVisible()
    assignee = await waitRouted(page)
    expect(firstLine).toContain(assignee)
    await expect(page.getByRole('cell', { name: 'Доступ и учётные записи' })).toBeVisible()
    await expect(page.getByText('Назначено').first()).toBeVisible()
    await shot(page, '05-client-ticket-card.png')
    await logout(page)
  })

  await test.step('назначенный агент видит обращение в очереди и запрашивает информацию', async () => {
    await login(page, agents[assignee])
    await page.getByRole('tab', { name: 'Мои' }).click()
    await search(page, first)
    await expect(page.getByRole('row', { name: first })).toBeVisible()
    await shot(page, '06-agent-queue.png')
    await openFound(page, first)
    await shot(page, '07-agent-ticket-card.png')
    const aiPanel = page.locator('aside')
    await expect(aiPanel.getByText('Резюме', { exact: true })).toBeVisible()
    await expect(aiPanel.getByText('Применено автоматически')).toBeVisible()
    await shot(page, '18-ai-panel.png')
    await page.getByRole('button', { name: 'Сгенерировать ответ' }).click()
    await expect(page.getByText('Черновик ИИ', { exact: true })).toBeVisible()
    const message = page.getByRole('textbox', { name: 'Сообщение' })
    await expect(message).not.toHaveValue('')
    replyDraft = (await message.inputValue()).trim()
    await shot(page, '19-reply-draft.png')
    await page.getByRole('button', { name: 'Отправить' }).click()
    await expect(page.getByRole('listitem').getByText(replyDraft, { exact: true })).toBeVisible()
    await page.getByRole('button', { name: 'Начать работу' }).click()
    await expect(page.getByText('В работе').first()).toBeVisible()
    await page.getByRole('button', { name: 'Запросить информацию' }).click()
    const dialog = await settled(page.getByRole('dialog'))
    await shot(page, '08-action-modal-wait.png')
    await dialog
      .getByRole('textbox', { name: 'Комментарий или причина' })
      .fill('Уточните, пожалуйста, путь к папке.')
    await dialog.getByRole('button', { name: 'Подтвердить' }).click()
    await expect(page.getByText('Ожидает клиента').first()).toBeVisible()
    await logout(page)
  })

  await test.step('ответ клиента возвращает обращение в работу, агент закрывает его', async () => {
    await login(page, 'client1@ticketflow.by')
    const bell = page.getByRole('button', { name: /Уведомления, непрочитанных/ })
    await expect(bell).toBeVisible()
    const notification = page
      .getByRole('button', { name: new RegExp(`${ticketNumber}: новый комментарий`) })
      .first()
    // Outbox публикуется асинхронно: при повторном открытии колокольчик запрашивает свежий список.
    await expect(async () => {
      await bell.click()
      try {
        await expect(notification).toBeVisible({ timeout: 2_000 })
      } catch (error) {
        await bell.click()
        throw error
      }
    }).toPass({ timeout: 20_000 })
    await settled(page.getByRole('tooltip'))
    await shot(page, '21-notifications.png')
    await notification.click()
    await expect(page.getByRole('heading', { name: new RegExp(first) })).toBeVisible()
    await page.getByRole('tab', { name: 'Переписка' }).click()
    await expect(page.getByRole('listitem').getByText(replyDraft, { exact: true })).toBeVisible()
    await page
      .getByRole('textbox', { name: 'Сообщение' })
      .fill('Папка projects/alpha, нужен доступ на чтение.')
    await page.getByRole('button', { name: 'Отправить' }).click()
    await expect(page.getByText('В работе').first()).toBeVisible()
    await logout(page)

    await login(page, agents[assignee])
    await page.getByRole('tab', { name: 'Мои' }).click()
    await openFound(page, first)
    await page.getByRole('button', { name: 'Решить' }).click()
    const resolve = page.getByRole('dialog')
    await resolve
      .getByRole('textbox', { name: 'Комментарий или причина' })
      .fill('Права на чтение выданы.')
    await resolve.getByRole('button', { name: 'Подтвердить' }).click()
    await expect(page.getByText('Решено').first()).toBeVisible()
    await logout(page)

    await login(page, 'client1@ticketflow.by')
    await openFound(page, first)
    await page.getByRole('button', { name: 'Оценить' }).click()
    const rate = page.getByRole('dialog')
    await rate.getByRole('radio').nth(4).click()
    await rate.getByRole('textbox', { name: 'Комментарий' }).fill('Спасибо, папка открылась.')
    await rate.getByRole('button', { name: 'Подтвердить' }).click()
    await page.getByRole('button', { name: 'Подтвердить решение' }).click()
    await expect(page.getByText('Закрыто').first()).toBeVisible()
  })

  await test.step('руководитель переназначает второе обращение', async () => {
    await createTicket(page, second)
    const current = await waitRouted(page)
    const other = firstLine.find((name) => name !== current)!
    await logout(page)

    await login(page, agents[current])
    await page.getByRole('tab', { name: 'Мои' }).click()
    await openFound(page, second)
    await page.getByRole('button', { name: 'Начать работу' }).click()
    await expect(page.getByText('В работе').first()).toBeVisible()
    await page.getByRole('button', { name: 'Эскалировать' }).click()
    await settled(page.getByRole('dialog'))
    await shot(page, '09-escalate-modal.png')
    await page.getByRole('dialog').getByRole('button', { name: 'Закрыть' }).click()
    await expect(page.getByRole('dialog')).toHaveCount(0)
    await logout(page)

    await login(page, 'supervisor@ticketflow.by')
    await page.getByRole('menuitem', { name: 'Все обращения' }).click()
    await search(page, second)
    await expect(page.getByText(second, { exact: true })).toBeVisible()
    await shot(page, '10-supervisor-all.png')
    await openFound(page, second)
    await page.getByRole('button', { name: 'Переназначить' }).click()
    const assign = await settled(page.getByRole('dialog'))
    await shot(page, '11-reassign-modal.png')
    await assign.getByRole('combobox', { name: 'Агент' }).click()
    await page.getByText(other, { exact: true }).click()
    await assign.getByRole('button', { name: 'Подтвердить' }).click()
    await expect(assign).toHaveCount(0)
    await expect(page.getByRole('cell', { name: other })).toBeVisible()
    await expect(page.getByText('В работе').first()).toBeVisible()
    await logout(page)

    // Новый исполнитель решает обращение: повторные прогоны не копят активную нагрузку агентов.
    await login(page, agents[other])
    await page.getByRole('tab', { name: 'Мои' }).click()
    await openFound(page, second)
    await page.getByRole('button', { name: 'Решить' }).click()
    const resolve = page.getByRole('dialog')
    await resolve
      .getByRole('textbox', { name: 'Комментарий или причина' })
      .fill('Доступ восстановлен.')
    await resolve.getByRole('button', { name: 'Подтвердить' }).click()
    await expect(page.getByText('Решено').first()).toBeVisible()
    await logout(page)
  })

  await test.step('администратор открывает справочники и создаёт сотрудника', async () => {
    await login(page, 'admin@ticketflow.by')
    await page.getByRole('button', { name: 'Создать сотрудника' }).click()
    const dialog = page.getByRole('dialog')
    const email = `e2e-${stamp}@ticketflow.test`
    await dialog.getByRole('textbox', { name: 'ФИО' }).fill('E2E Агент')
    await dialog.getByRole('textbox', { name: 'E-mail' }).fill(email)
    await dialog.getByRole('textbox', { name: 'Пароль' }).fill(password)
    await dialog.getByRole('button', { name: 'Создать' }).click()
    await expect(page.getByText(email)).toBeVisible()
    // В кадре остаются только демо-учётки и сотрудник этого прогона.
    await page.getByPlaceholder('Поиск').fill('ticketflow')
    await expect(page).toHaveURL((url) => url.searchParams.get('q') === 'ticketflow')
    await expect(page.getByText(email)).toBeVisible()
    await shot(page, '12-admin-users.png')

    await page.getByRole('menuitem', { name: 'Группы' }).click()
    await expect(page.getByText('Первая линия')).toBeVisible()
    await shot(page, '13-admin-groups.png')
    await page.getByRole('menuitem', { name: 'Категории' }).click()
    await expect(page.getByText('Доступ и учётные записи')).toBeVisible()
    await shot(page, '14-admin-categories.png')
    await page.getByRole('menuitem', { name: 'SLA-политики' }).click()
    await expect(page.getByText('Критический')).toBeVisible()
    await shot(page, '15-admin-sla.png')
    await page.getByRole('menuitem', { name: 'Календарь' }).click()
    await expect(page.getByRole('button', { name: 'Синхронизировать год' })).toBeVisible()
    await expect(page.getByText('январь')).toBeVisible()
    await shot(page, '16-admin-calendar.png')
    await page.getByRole('menuitem', { name: 'Настройки' }).click()
    await expect(page.getByText('routing.max_active_tickets_per_agent')).toBeVisible()
    await shot(page, '17-admin-settings.png')
  })

  await test.step('выход отзывает refresh-cookie', async () => {
    const saved = (await context.cookies()).find((cookie) => cookie.name === 'refresh_token')
    expect(saved?.value).toBeTruthy()
    await logout(page)
    const response = await page.request.post('/api/v1/auth/refresh', {
      headers: { Cookie: `refresh_token=${saved?.value}` },
    })
    expect(response.status()).toBe(401)
  })
})
