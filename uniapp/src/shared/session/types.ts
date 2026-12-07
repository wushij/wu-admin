/** 会话基础类型（L3 shared/session，禁止依赖 iam 子域） */

export interface LoginForm {
  loginType?: 'account' | 'sms' | 'email'
  username?: string
  password?: string
  phone?: string
  email?: string
  emailCode?: string
  uuid?: string
  code?: string
  rememberMe?: boolean
}

/** 登录响应（移动端须读取 token 字段） */
export interface LoginResult {
  userId: number
  username: string
  nickname?: string
  token?: string
}

export interface MenuTreeNode {
  id: number
  name: string
  permission?: string
  type?: number
  sort?: number
  parentId?: number
  path?: string
  icon?: string
  status?: number
  component?: string
  children?: MenuTreeNode[]
}

export interface AuthInfo {
  userId: number
  username: string
  nickname?: string
  avatar?: string
  roles?: string[]
  permissions?: string[]
  menus?: MenuTreeNode[]
}
