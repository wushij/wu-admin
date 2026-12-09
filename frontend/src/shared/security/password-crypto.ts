import { encryptSm2 } from './crypto'
import { getSecurityConfig } from './security-config'

/**
 * 口令传输加密统一入口。
 *
 * <p>前端所有「提交密码」的入口（登录、注册、修改密码、短信/邮箱重置、后台重置）
 * 都应经过这里，避免出现「只有登录加密、其它入口明文」的不一致。</p>
 *
 * <p><b>三种情形：</b></p>
 * <ul>
 *   <li>服务端明确关闭口令加密（{@code sm2EncryptEnabled === false}）：原样返回，由部署方决定是否接受明文；</li>
 *   <li>服务端启用了口令加密但公钥尚未下发：抛错。此时把明文发出去违背开关语义，
 *       也说明配置接口异常或尚未加载完成，应让用户刷新重试；</li>
 *   <li>正常情形：用公钥加密，加密失败同样抛错，绝不回落明文。</li>
 * </ul>
 *
 * @param plain 明文口令
 * @returns 以 {@code sm2:} 为前缀的密文，或（服务端明确关闭时）原明文
 * @throws Error 公钥未就绪或加密失败
 */
export function encryptPasswordForTransport(plain: string): string {
  if (!plain) return plain
  const secConfig = getSecurityConfig()
  if (secConfig.sm2EncryptEnabled === false) {
    return plain
  }
  if (!secConfig.sm2PublicKey) {
    throw new Error('安全公钥尚未就绪，请刷新页面后重试')
  }
  return encryptSm2(plain, secConfig.sm2PublicKey)
}
