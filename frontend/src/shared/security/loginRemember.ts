/**
 * 登录页「记住我」本地凭据（仅前端，勿在公共设备使用）。
 *
 * <p>只保存账号或手机号，**不保存口令**。此前实现把口令做一次 Base64 编码
 * 就写进 localStorage，而 Base64 不是加密，任何能执行脚本的攻击者
 * 都能直接还原出明文口令。「记住我」的体验因此收敛为「回填账号」，
 * 口令必须每次手动输入；若确实需要免密登录，应实现服务端的长期令牌，
 * 而不是把口令留在浏览器里。</p>
 */
export const LOGIN_REMEMBER_STORAGE_KEY = 'login-remember'

export type LoginRememberMode = 'account' | 'sms'

export interface LoginRememberPayload {
  mode: LoginRememberMode
  rememberMe: true
  username?: string
  phone?: string
}

export function loadLoginRemember(): LoginRememberPayload | null {
  try {
    const raw = localStorage.getItem(LOGIN_REMEMBER_STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as {
      mode?: LoginRememberMode
      rememberMe?: boolean
      username?: string
      phone?: string
      password?: string
      passwordEnc?: string
    }
    if (parsed.rememberMe !== true || !parsed.mode) return null
    const payload: LoginRememberPayload = {
      mode: parsed.mode,
      rememberMe: true,
    }
    if (parsed.username) payload.username = parsed.username
    if (parsed.phone) payload.phone = parsed.phone
    // 历史版本曾把口令写进本地存储：一旦读到就立刻重写，把口令从浏览器里抹掉
    if (parsed.passwordEnc || parsed.password) {
      saveLoginRemember(payload)
    }
    return payload
  } catch {
    return null
  }
}

export function saveLoginRemember(payload: LoginRememberPayload): void {
  const stored: Record<string, unknown> = {
    mode: payload.mode,
    rememberMe: true,
  }
  if (payload.username) stored.username = payload.username
  if (payload.phone) stored.phone = payload.phone
  localStorage.setItem(LOGIN_REMEMBER_STORAGE_KEY, JSON.stringify(stored))
}

export function clearLoginRemember(): void {
  localStorage.removeItem(LOGIN_REMEMBER_STORAGE_KEY)
}
