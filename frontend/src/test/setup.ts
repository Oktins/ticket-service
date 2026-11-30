import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'

afterEach(() => cleanup())

Object.defineProperty(window, 'matchMedia', {
  writable: true,
  value: (query: string) => ({
    matches: false,
    media: query,
    onchange: null,
    addListener: () => undefined,
    removeListener: () => undefined,
    addEventListener: () => undefined,
    removeEventListener: () => undefined,
    dispatchEvent: () => false,
  }),
})

class ResizeObserverStub {
  observe() {}
  unobserve() {}
  disconnect() {}
}

window.ResizeObserver = ResizeObserverStub

// jsdom не вычисляет стили полосы прокрутки, которые Ant Design запрашивает при открытии модалки.
const computedStyle = window.getComputedStyle.bind(window)
window.getComputedStyle = (element, pseudoElement) =>
  computedStyle(element, pseudoElement === '::-webkit-scrollbar' ? undefined : pseudoElement)
