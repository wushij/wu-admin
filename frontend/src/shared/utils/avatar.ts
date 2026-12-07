import { withTokenQuery } from './file-url'

/**
 * 头像 URL 拼接与解析（纯函数）。
 *
 * <p>从 utils/chat/chat-avatar 抽离到 shared/utils 后，dashboard 等页面可直接复用，
 * 不再经 chat 域间接依赖 api/system/file。</p>
 */

/** 聊天头像：优先用实时用户资料，其次消息/联系人里存的地址 */
export function avatarFallback(name?: string | null) {
  return (name || 'U').charAt(0).toUpperCase()
}

/** 将存储的头像地址转换为可直接渲染的同源 URL */
export function toAvatarSrc(url?: string | null): string | undefined {
  if (!url?.trim()) return undefined
  const u = url.trim()
  if (u.startsWith('http://') || u.startsWith('https://')) return u
  const path = u.startsWith('/api') ? u : u.startsWith('/') ? `/api${u}` : `/api/${u}`
  return withTokenQuery(path)
}

/** 由用户头像列表构建 userId → avatar 映射 */
export function buildUserAvatarMap(
  entries: Array<{ userId: number; avatar?: string | null }>,
) {
  const map = new Map<number, string>()
  entries.forEach(({ userId, avatar }) => {
    if (avatar) map.set(userId, avatar)
  })
  return map
}

/** 解析聊天头像：优先实时用户资料，其次消息中存储的地址 */
export function resolveChatAvatar(
  userId: number | undefined,
  avatarMap: Map<number, string>,
  storedAvatar?: string | null,
) {
  let raw: string | undefined
  if (userId != null) {
    raw = avatarMap.get(userId)
  }
  if (!raw) raw = storedAvatar || undefined
  return toAvatarSrc(raw)
}
