import { describe, expect, it } from 'vitest'

import { availableActions, type Actor, type TicketFacts } from './availableActions'

const agent = (id = 7, groupIds: number[] = [3]): Actor => ({ id, role: 'AGENT', groupIds })
const supervisor = (id = 8): Actor => ({ id, role: 'SUPERVISOR', groupIds: [] })
const client = (id = 4): Actor => ({ id, role: 'CLIENT', groupIds: [] })
const admin: Actor = { id: 1, role: 'ADMIN', groupIds: [] }

function ticket(patch: TicketFacts): TicketFacts {
  return {
    status: 'NEW',
    clientId: 4,
    assigneeId: undefined,
    groupId: 3,
    hasFeedback: false,
    ...patch,
  }
}

describe('availableActions', () => {
  const cases: Array<[string, Actor, TicketFacts, string[]]> = [
    ['клиент-автор, новое', client(), ticket({ status: 'NEW' }), ['CANCEL', 'COMMENT']],
    [
      'клиент-автор, назначено',
      client(),
      ticket({ status: 'ASSIGNED', assigneeId: 7 }),
      ['CANCEL', 'COMMENT'],
    ],
    [
      'клиент-автор, в работе',
      client(),
      ticket({ status: 'IN_PROGRESS', assigneeId: 7 }),
      ['COMMENT'],
    ],
    [
      'клиент-автор, ждём клиента',
      client(),
      ticket({ status: 'WAITING_CUSTOMER', assigneeId: 7 }),
      ['COMMENT'],
    ],
    [
      'клиент-автор, решено без оценки',
      client(),
      ticket({ status: 'RESOLVED', assigneeId: 7 }),
      ['CLOSE', 'REOPEN', 'COMMENT', 'RATE'],
    ],
    [
      'клиент-автор, решено с оценкой',
      client(),
      ticket({ status: 'RESOLVED', assigneeId: 7, hasFeedback: true }),
      ['CLOSE', 'REOPEN', 'COMMENT'],
    ],
    [
      'клиент-автор, закрыто без оценки',
      client(),
      ticket({ status: 'CLOSED', assigneeId: 7 }),
      ['RATE'],
    ],
    [
      'клиент-автор, закрыто с оценкой',
      client(),
      ticket({ status: 'CLOSED', assigneeId: 7, hasFeedback: true }),
      [],
    ],
    ['клиент-автор, отменено', client(), ticket({ status: 'CANCELLED' }), []],
    ['чужой клиент', client(9), ticket({ status: 'NEW', clientId: 4 }), []],
    ['агент группы, новое', agent(), ticket({ status: 'NEW' }), ['TAKE', 'CLASSIFY', 'COMMENT']],
    [
      'агент не из группы, новое',
      agent(7, [9]),
      ticket({ status: 'NEW' }),
      ['CLASSIFY', 'COMMENT'],
    ],
    [
      'исполнитель, назначено',
      agent(),
      ticket({ status: 'ASSIGNED', assigneeId: 7 }),
      ['START', 'ESCALATE', 'CLASSIFY', 'COMMENT'],
    ],
    [
      'агент не исполнитель, назначено',
      agent(6),
      ticket({ status: 'ASSIGNED', assigneeId: 7 }),
      ['CLASSIFY', 'COMMENT'],
    ],
    [
      'исполнитель, в работе',
      agent(),
      ticket({ status: 'IN_PROGRESS', assigneeId: 7 }),
      ['WAIT_CUSTOMER', 'RESOLVE', 'ESCALATE', 'CLASSIFY', 'COMMENT'],
    ],
    [
      'исполнитель, ждём клиента',
      agent(),
      ticket({ status: 'WAITING_CUSTOMER', assigneeId: 7 }),
      ['RESUME', 'CLASSIFY', 'COMMENT'],
    ],
    ['агент, решено', agent(), ticket({ status: 'RESOLVED', assigneeId: 7 }), ['COMMENT']],
    ['агент, закрыто', agent(), ticket({ status: 'CLOSED', assigneeId: 7 }), []],
    ['агент, отменено', agent(), ticket({ status: 'CANCELLED' }), []],
    [
      'руководитель, новое',
      supervisor(),
      ticket({ status: 'NEW' }),
      ['ESCALATE', 'REASSIGN', 'CLASSIFY', 'COMMENT'],
    ],
    [
      'руководитель, назначено',
      supervisor(),
      ticket({ status: 'ASSIGNED', assigneeId: 7 }),
      ['ESCALATE', 'REASSIGN', 'CLASSIFY', 'COMMENT'],
    ],
    [
      'руководитель, в работе',
      supervisor(),
      ticket({ status: 'IN_PROGRESS', assigneeId: 7 }),
      ['ESCALATE', 'REASSIGN', 'CLASSIFY', 'COMMENT'],
    ],
    [
      'руководитель, ждём клиента',
      supervisor(),
      ticket({ status: 'WAITING_CUSTOMER', assigneeId: 7 }),
      ['REASSIGN', 'CLASSIFY', 'COMMENT'],
    ],
    [
      'руководитель-исполнитель, назначено',
      supervisor(7),
      ticket({ status: 'ASSIGNED', assigneeId: 7 }),
      ['START', 'ESCALATE', 'REASSIGN', 'CLASSIFY', 'COMMENT'],
    ],
    [
      'руководитель, решено',
      supervisor(),
      ticket({ status: 'RESOLVED', assigneeId: 7 }),
      ['COMMENT'],
    ],
    ['руководитель, закрыто', supervisor(), ticket({ status: 'CLOSED' }), []],
    ['руководитель, отменено', supervisor(), ticket({ status: 'CANCELLED' }), []],
  ]

  it.each(cases)('%s', (_title, actor, facts, expected) => {
    expect(availableActions(actor, facts)).toEqual(expected)
  })

  it('администратор не получает действий ни в одном статусе', () => {
    for (const status of [
      'NEW',
      'ASSIGNED',
      'IN_PROGRESS',
      'WAITING_CUSTOMER',
      'RESOLVED',
      'CLOSED',
      'CANCELLED',
    ] as const) {
      expect(availableActions(admin, ticket({ status, assigneeId: 1 }))).toEqual([])
    }
  })
})
