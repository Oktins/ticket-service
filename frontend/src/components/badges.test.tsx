import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'

import { SlaBadge } from './SlaBadge'
import { StatusTag } from './StatusTag'

describe('метки статуса и SLA', () => {
  it('показывает русские названия и цвета', () => {
    const { container } = render(
      <>
        <StatusTag status="NEW" />
        <SlaBadge status="BREACHED" />
        <SlaBadge status="ON_TRACK" paused />
      </>,
    )
    expect(screen.getByText('Новое')).toBeInTheDocument()
    expect(screen.getByText('Нарушен').className).toContain('red')
    expect(screen.getByText('Пауза')).toBeInTheDocument()
    expect(container.querySelector('.ant-tag-red')).toBeTruthy()
  })
})
