import { MutationCache, QueryCache, QueryClient } from '@tanstack/react-query'

import { notifyError } from '../lib/notify'

export const queryClient = new QueryClient({
  queryCache: new QueryCache({
    onError: (error) => notifyError(error),
  }),
  mutationCache: new MutationCache({
    onError: (error) => notifyError(error),
  }),
  defaultOptions: {
    queries: { retry: false, refetchOnWindowFocus: false },
  },
})
