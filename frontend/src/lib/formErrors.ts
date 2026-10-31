import type { FieldPath, FieldValues, UseFormSetError } from 'react-hook-form'
import type { ZodError } from 'zod'

import { ApiError } from '../api/types'

export function applyZodError<T extends FieldValues>(
  error: ZodError,
  setError: UseFormSetError<T>,
) {
  for (const issue of error.issues) {
    const field = issue.path[0]
    if (typeof field === 'string') {
      setError(field as FieldPath<T>, { message: issue.message })
    }
  }
}

export function applyApiErrors<T extends FieldValues>(
  error: unknown,
  setError: UseFormSetError<T>,
) {
  if (!(error instanceof ApiError)) {
    return
  }
  for (const item of error.errors) {
    setError(item.field as FieldPath<T>, { message: item.message })
  }
}
