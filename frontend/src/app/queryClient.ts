import { MutationCache, QueryCache, QueryClient } from '@tanstack/react-query'

import { notifyError } from '../lib/notify'

export const queryClient = new QueryClient({
  queryCache: new QueryCache({
    // Фоновые опросы с meta.silent не показывают всплывающую ошибку.
    onError: (error, query) => {
      if (!query.meta?.silent) {
        notifyError(error)
      }
    },
  }),
  mutationCache: new MutationCache({
    // Мутация с meta.silent сама показывает ошибку рядом с формой.
    onError: (error, _variables, _context, mutation) => {
      if (!mutation.meta?.silent) {
        notifyError(error)
      }
    },
  }),
  defaultOptions: {
    queries: { retry: false, refetchOnWindowFocus: false },
  },
})
