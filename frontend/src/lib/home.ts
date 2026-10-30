import type { Role } from '../api/types'

export function homePath(role?: Role | null): string {
  if (role === 'CLIENT') {
    return '/tickets'
  }
  if (role === 'ADMIN') {
    return '/admin/users'
  }
  if (role === 'AGENT' || role === 'SUPERVISOR') {
    return '/queue'
  }
  return '/login'
}
