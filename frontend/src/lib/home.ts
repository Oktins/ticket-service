import type { Role } from '../api/types'

export function homePath(role?: Role | null): string {
  if (role === 'CLIENT') {
    return '/tickets'
  }
  if (role === 'ADMIN') {
    return '/admin/users'
  }
  if (role === 'SUPERVISOR') {
    return '/dashboard'
  }
  if (role === 'AGENT') {
    return '/queue'
  }
  return '/login'
}
