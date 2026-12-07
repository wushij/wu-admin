import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import type { MenuTreeNode } from '@/shared/http/types'
import { login, getInfo, logout as logoutApi } from '@/shared/session/api'
import type { LoginForm, AuthInfo } from '@/shared/http/types'
import { APP_EVENTS, emitAppEvent } from '@/shared/contracts/events'
import { resetSecurityConfig, requestSessionSignKey, setSecurityConfig } from '@/shared/security/security-config'
import http from '@/shared/http/request'

/** 登录后内存中的用户信息（与 /auth/info 字段子集一致） */
export type UserInfo = Partial<
  Pick<AuthInfo, 'userId' | 'username' | 'nickname' | 'avatar' | 'roles' | 'permissions'>
>

export type { MenuTreeNode as MenuItem } from '@/shared/http/types'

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
    // 刷新页面或进入前，优先初始化签名密钥
    await initSessionKey()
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
  }

  const refreshUserStore = async () => {
    try {
      await getUserInfo()
    } catch (error) {
      console.error('刷新用户信息失败:', error)
      logout()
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
    refreshUserStore,
    logout,
    logoutAction,
    patchUserInfo,
  }
})
