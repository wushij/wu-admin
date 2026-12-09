import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import type { MenuTreeNode } from '@/shared/http/types'
import { login, getInfo, logout as logoutApi } from '@/shared/session/api'
import type { LoginForm, AuthInfo } from '@/shared/http/types'
import { APP_EVENTS, emitAppEvent } from '@/shared/contracts/events'
import {
  getSecurityConfig,
  isSessionAuthFailureError,
  resetSecurityConfig,
  requestSessionSignKey,
  setSecurityConfig,
} from '@/shared/security/security-config'
import http from '@/shared/http/request'

/** 登录后内存中的用户信息（与 /auth/info 字段子集一致） */
export type UserInfo = Partial<
  Pick<AuthInfo, 'userId' | 'username' | 'nickname' | 'avatar' | 'roles' | 'permissions'>
>

export type { MenuTreeNode as MenuItem } from '@/shared/http/types'

/** 进行中的用户信息请求：登录成功、路由守卫、布局初始化并发触发时只发一次 /auth/info */
let userInfoPromise: Promise<Awaited<ReturnType<typeof getInfo>>> | null = null

export const useUserStore = defineStore('user', () => {
  const userInfo = ref<UserInfo>({})
  const menus = ref<MenuTreeNode[]>([])

  const isLoggedIn = computed(() => userInfo.value.userId != null)

  const initSessionKey = async () => {
    try {
      await requestSessionSignKey(http)
    } catch {
      // 忽略
    }
  }

  const loginAction = async (loginForm: LoginForm) => {
    const res = await login(loginForm)
    // 优先使用服务端随登录响应原子下发的会话临时密钥（零时延、零网络竞态）
    const loginData = res.data as { sm3SignKey?: string; sm4Key?: string } | null
    const signKey = loginData?.sm3SignKey
    const sm4Key = loginData?.sm4Key
    if (signKey || sm4Key) {
      setSecurityConfig({
        sm3SignKey: signKey,
        sm4Key: sm4Key,
      })
    } else {
      // 兼容兜底：若未返回则再异步尝试协商拉取
      try {
        await initSessionKey()
      } catch (e) {
        console.warn('初始化会话密钥失败，由后续拦截器自愈机制兜底:', e)
      }
    }
    userInfo.value = {
      userId: res.data.userId,
      username: res.data.username,
      nickname: res.data.nickname,
    }
    return res
  }

  const getUserInfo = async () => {
    if (userInfoPromise) return userInfoPromise
    const promise = (async () => {
      // 刷新页面或冷启动探测前，优先初始化签名密钥；
      // 若站点已开启签名/加密且密钥协商明确失败（如未登录 400 或旧 Cookie 过期 401），
      // 立即中止，不再继续调用 /auth/info 触发二次失败与冷却期误弹窗。
      const sec = getSecurityConfig()
      if (!sec.sm3SignKey && !sec.sm4Key && (sec.sm3SignEnabled || sec.sm4EncryptEnabled)) {
        try {
          await requestSessionSignKey(http)
        } catch (err) {
          // 网络抖动或后端重启 5xx 时短暂等待并自愈重试一次；明确的 400/401/403 鉴权失效直接向上抛出
          if (isSessionAuthFailureError(err)) {
            throw err
          }
          await new Promise((resolve) => setTimeout(resolve, 250))
          await requestSessionSignKey(http)
        }
      } else {
        await initSessionKey()
      }
      const res = await getInfo()
      userInfo.value = {
        userId: res.data.userId,
        username: res.data.username,
        nickname: res.data.nickname,
        avatar: res.data.avatar,
        roles: res.data.roles || [],
        permissions: res.data.permissions || [],
      }
      menus.value = res.data.menus || []
      return res
    })()
    userInfoPromise = promise
    try {
      return await promise
    } finally {
      if (userInfoPromise === promise) userInfoPromise = null
    }
  }

  /** 已持有用户信息与菜单树时直接复用，避免布局初始化重复拉取 /auth/info */
  const ensureUserLoaded = async () => {
    if (userInfo.value.userId != null && menus.value.length > 0) return
    await getUserInfo()
  }

  const refreshUserStore = async () => {
    try {
      await getUserInfo()
    } catch (error) {
      console.error('刷新用户信息失败:', error)
      // 仅在明确鉴权/会话失效时清理登录态；网络或 5xx 抖动保留现有内存态避免误踢
      if (isSessionAuthFailureError(error)) {
        logout()
      }
      throw error
    }
  }

  const logout = () => {
    // 登出时，清空签名密钥闭包配置
    resetSecurityConfig()
    userInfo.value = {}
    menus.value = []
    // 广播登出事件：消息 WS、监控轮询、标签页等订阅方各自清理，避免 store 间直接互引
    emitAppEvent(APP_EVENTS.AUTH_LOGOUT)
  }

  const logoutAction = async () => {
    try {
      if (isLoggedIn.value) {
        await logoutApi()
      }
    } catch (error) {
      console.warn('调用退出接口失败，执行本地清理', error)
    } finally {
      logout()
    }
  }

  const patchUserInfo = (partial: Partial<UserInfo>) => {
    userInfo.value = { ...userInfo.value, ...partial }
  }

  return {
    userInfo,
    menus,
    isLoggedIn,
    loginAction,
    getUserInfo,
    ensureUserLoaded,
    refreshUserStore,
    logout,
    logoutAction,
    patchUserInfo,
  }
})
