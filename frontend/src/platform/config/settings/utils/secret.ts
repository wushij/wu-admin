/**
 * 敏感字段（密钥 / 密码 / 私钥）展示与提交的统一约定。
 *
 * <p>后端对已配置的敏感字段只返回掩码（如 {@code ••••••••}），前端无法拿到明文，
 * 因此输入框里再放一个「眼睛」也看不到真实值，只会造成视觉噪音。统一做法：</p>
 *
 * <ol>
 *   <li>掩码值不填入输入框，加载时清空；</li>
 *   <li>输入框用 {@code type="password"}（不开启 show-password），空值显示占位提示；</li>
 *   <li>已配置时占位提示「已配置有效 xxx（留空保持不变）」；</li>
 *   <li>保存时留空即可，后端会保留旧值（mergeSensitiveFields）。</li>
 * </ol>
 */

/** 与后端 SysConfigGroupController.MASK_PLACEHOLDER 保持一致 */
export const MASK_PLACEHOLDER = '••••••••••••••••••••••••••••'

/** 是否为后端下发的掩码值（圆点掩码或纯星号掩码） */
export function isMaskedSecret(value: unknown): boolean {
  if (typeof value !== 'string') {
    return false
  }
  const trimmed = value.trim()
  if (!trimmed) {
    return false
  }
  return trimmed.startsWith('••') || /^\*{6,}$/.test(trimmed)
}

/** 生成敏感字段占位提示：已配置时提示留空保持不变 */
export function secretPlaceholder(configured: boolean | undefined, label: string, fallback: string): string {
  return configured ? `已配置有效${label}（留空保持不变）` : fallback
}

/**
 * 递归清理对象中的掩码值，并记录「已配置」的字段路径。
 *
 * <p>路径格式：{@code group.field}、{@code group.nested.field}、{@code group.list[0].field}。
 * 返回值用于替换服务端 JSON 后再合并进表单，避免掩码字符进入输入框。</p>
 */
export function scrubMaskedSecrets(
  node: unknown,
  path: string,
  configured: Record<string, boolean>,
): unknown {
  if (Array.isArray(node)) {
    return node.map((item, index) => scrubMaskedSecrets(item, `${path}[${index}]`, configured))
  }
  if (node && typeof node === 'object') {
    const result: Record<string, unknown> = {}
    for (const [key, value] of Object.entries(node as Record<string, unknown>)) {
      const childPath = path ? `${path}.${key}` : key
      if (isMaskedSecret(value)) {
        configured[childPath] = true
        result[key] = ''
      } else {
        result[key] = scrubMaskedSecrets(value, childPath, configured)
      }
    }
    return result
  }
  return node
}
