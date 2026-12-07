import { describe, expect, it } from 'vitest'
import {
  isAtMeMessage,
  isGroupNotifyMuted,
  isViewingChat,
  resolvePushTitle,
  shouldCountGroupUnread,
  shouldNotifyChat,
  shouldNotifyGroupChat,
} from '@/shared/messaging/message-push'

describe('platform/messaging/notice/message-push', () => {
  it('推送标题按消息类型生成', () => {
    expect(resolvePushTitle({ type: 'notice', title: '系统维护' })).toBe('系统维护')
    expect(resolvePushTitle({ type: 'groupChat', senderName: '张三' })).toBe('张三(群消息)')
    expect(resolvePushTitle({ type: 'groupChat', senderName: '张三', atMe: true })).toBe('[有人@你] 张三(群消息)')
    expect(resolvePushTitle({ type: 'chat' })).toBe('新消息')
  })

  it('正在查看的会话不重复通知', () => {
    const active = { type: 'group' as const, id: 9 }
    expect(isViewingChat(active, { type: 'groupChat', groupId: 9 })).toBe(true)
    expect(shouldNotifyChat(active, { type: 'groupChat', groupId: 10 })).toBe(true)
  })

  it('免打扰群仅在 @ 我 时通知与计数', () => {
    const muted = { 9: true }
    expect(isGroupNotifyMuted(9, muted)).toBe(true)
    expect(shouldNotifyGroupChat({ type: 'groupChat', groupId: 9 }, muted)).toBe(false)
    expect(shouldNotifyGroupChat({ type: 'groupChat', groupId: 9, atMe: true }, muted)).toBe(true)
    expect(shouldCountGroupUnread({ type: 'groupChat', groupId: 9 }, muted)).toBe(false)
    expect(shouldCountGroupUnread({ type: 'groupChat', groupId: 9, atMe: true }, muted)).toBe(true)
  })

  it('@ 我 判定', () => {
    expect(isAtMeMessage({ type: 'groupChat', atMe: true })).toBe(true)
    expect(isAtMeMessage({ type: 'groupChat' })).toBe(false)
  })
})
