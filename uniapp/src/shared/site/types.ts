/** 站点公开配置类型（L3 shared/site，供认证页与全局 store 共享） */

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
  /** 是否启用接口 SM4 加密 */
  sm4EncryptEnabled?: boolean
  /** 是否启用接口 HMAC-SM3 签名（sm2SignEnabled 为历史开关名） */
  sm2SignEnabled?: boolean
  sm3SignEnabled?: boolean
  /** 是否启用高敏感口令 SM2 加密 */
  sm2EncryptEnabled?: boolean
  /** 后端下发的 SM2 公钥 */
  sm2PublicKey?: string
  /** 是否启用数据库 PII 字段加密（服务端配置文件控制，页面只读展示真实值） */
  dbEncryptEnabled?: boolean
  /** 是否已配置盲索引密钥（服务端配置文件控制，页面只读展示真实值） */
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
