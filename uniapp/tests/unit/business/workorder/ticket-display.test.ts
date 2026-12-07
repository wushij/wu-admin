import { describe, expect, it } from 'vitest'
import { isTicketPendingForUser } from '@/business/workorder/ticket/utils/ticket-display'
import type { TicketVO } from '@/shared/workorder/ticket/types'

function ticket(patch: Partial<TicketVO>): Pick<TicketVO, 'status' | 'assigneeUserId'> {
  return { status: 'OPEN', assigneeUserId: 0, ...patch }
}

describe('business/workorder/ticket/ticket-display', () => {
  it('未登录用户不判定为待处理', () => {
    expect(isTicketPendingForUser(ticket({ assigneeUserId: 0 }), null)).toBe(false)
  })

  it('非 OPEN 状态不判定为待处理', () => {
    expect(isTicketPendingForUser(ticket({ status: 'DONE', assigneeUserId: 1 }), 1)).toBe(false)
  })

  it('全员通知（assignee=0）对任意用户均为待处理', () => {
    expect(isTicketPendingForUser(ticket({ assigneeUserId: 0 }), 99)).toBe(true)
  })

  it('指定负责人仅本人待处理', () => {
    expect(isTicketPendingForUser(ticket({ assigneeUserId: 7 }), 7)).toBe(true)
    expect(isTicketPendingForUser(ticket({ assigneeUserId: 7 }), 8)).toBe(false)
  })
})
