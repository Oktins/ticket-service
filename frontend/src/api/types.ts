import type { components } from './schema'

export type Schemas = components['schemas']

export type User = Schemas['UserResponse']
export type AuthResponse = Schemas['AuthResponse']
export type Role = NonNullable<User['role']>
export type TicketStatus = NonNullable<Schemas['TicketSummaryResponse']['status']>
export type Priority = NonNullable<Schemas['TicketSummaryResponse']['priority']>
export type SlaStatus = NonNullable<Schemas['TicketSummaryResponse']['slaStatus']>
export type TicketChannel = NonNullable<Schemas['TicketSummaryResponse']['channel']>
export type DayType = NonNullable<Schemas['CalendarOverrideRequest']['dayType']>
export type HistoryEventType = NonNullable<Schemas['HistoryResponse']['eventType']>
export type TransitionAction = Schemas['TransitionRequest']['action']
export type TicketSummary = Schemas['TicketSummaryResponse']
export type TicketDetails = Schemas['TicketDetailsResponse']
export type TicketPage = Schemas['PageResponseTicketSummaryResponse']
export type UserAdmin = Schemas['UserAdminResponse']
export type UserPage = Schemas['PageResponseUserAdminResponse']
export type Category = Schemas['CategoryResponse']
export type Group = Schemas['GroupResponse']
export type Member = Schemas['MemberResponse']
export type SlaPolicy = Schemas['SlaPolicyResponse']
export type Setting = Schemas['SettingResponse']
export type CalendarDay = Schemas['CalendarDayResponse']
export type Comment = Schemas['CommentResponse']
export type HistoryEvent = Schemas['HistoryResponse']
export type Feedback = Schemas['FeedbackResponse']
export type Keyword = Schemas['KeywordResponse']
export type AiSuggestion = Schemas['AiSuggestionResponse']
export type AiSuggestionStatus = NonNullable<AiSuggestion['status']>
export type Sentiment = NonNullable<AiSuggestion['sentiment']>
export type Article = Schemas['ArticleResponse']
export type AskResponse = Schemas['AskResponse']
export type Notification = Schemas['NotificationResponse']
export type NotificationPage = Schemas['PageResponseNotificationResponse']

export type FieldError = { field: string; message: string }

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly detail: string
  readonly errors: FieldError[]
  readonly traceId?: string

  constructor(
    status: number,
    code: string,
    detail: string,
    errors: FieldError[] = [],
    traceId?: string,
  ) {
    super(detail)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.detail = detail
    this.errors = errors
    this.traceId = traceId
  }
}
