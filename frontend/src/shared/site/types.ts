/**
 * 站点公开配置类型（/auth/config 响应结构）。
 *
 * <p>从 types/config 下沉至 shared/site，使 shared 层不再依赖 platform/config 的业务类型。</p>
 */

export interface SiteConfig {
  platformName?: string
  platformSubtitle?: string
  loginWelcome?: string
  registerTitle?: string
  copyright?: string
  icpEnabled?: boolean
  icpNumber?: string
  icpUrl?: string
}

export interface LoginConfig {
  captchaEnabled?: boolean
  captchaType?: string
  smsLoginEnabled?: boolean
  smsLoginSliderCaptchaEnabled?: boolean
  emailLoginEnabled?: boolean
  emailLoginSliderCaptchaEnabled?: boolean
  rememberMe?: boolean
  smsEnabled?: boolean
  emailEnabled?: boolean
}

export interface RegisterConfig {
  enabled?: boolean
  captchaEnabled?: boolean
  captchaType?: string
  minPasswordLength?: number
}

export interface SecurityPublicConfig {
  disableDevtool?: boolean
  /** 是否启用接口 SM4 加密（密钥由后端运行时下发，前端不硬编码） */
  sm4EncryptEnabled?: boolean
  /** 是否启用接口 HMAC-SM3 签名（sm2SignEnabled 为历史开关名） */
  sm2SignEnabled?: boolean
  sm3SignEnabled?: boolean
  /** 是否启用密码 SM2 非对称加密 */
  sm2EncryptEnabled?: boolean
  /** 密码加密使用的 SM2 公钥（十六进制 HEX） */
  sm2PublicKey?: string
  /**
   * 字段级加密是否已开启（服务端配置文件 app.security.crypto.db-encrypt-enabled 控制）。
   * 页面只读展示，不可在后台修改。
   */
  dbEncryptEnabled?: boolean
  /** 盲索引密钥是否已配置（服务端配置文件控制，页面只读展示） */
  blindIndexEnabled?: boolean
  /** 当前活跃 SM2 公钥版本号（服务端配置文件控制） */
  sm2KeyVersion?: number
}

export interface AiPublicConfig {
  assistantEnabled?: boolean
}

export interface AuthPublicConfig {
  site?: SiteConfig
  login?: LoginConfig
  register?: RegisterConfig
  security?: SecurityPublicConfig
  ai?: AiPublicConfig
}
