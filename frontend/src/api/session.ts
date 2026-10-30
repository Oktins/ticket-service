import { create } from 'zustand'

import type { AuthResponse, User } from './types'

type SessionState = {
  accessToken: string | null
  user: User | null
  setSession: (auth: AuthResponse) => void
  clear: () => void
}

/** Access-токен живёт только в памяти этой вкладки. */
export const useSession = create<SessionState>((set) => ({
  accessToken: null,
  user: null,
  setSession: (auth) => set({ accessToken: auth.accessToken ?? null, user: auth.user ?? null }),
  clear: () => set({ accessToken: null, user: null }),
}))
