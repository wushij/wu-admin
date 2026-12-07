import type { StorageConfigVO } from '@/platform/config/settings/types'

/**
 * 存储配置表单状态。
 *
 * <p>VO 不含明文密钥回显字段，表单额外持有三类 SecretKey 的输入草稿。</p>
 */
export type StorageFormState = StorageConfigVO & {
  minioSecretKey?: string
  cosSecretKey?: string
  ossAccessKeySecret?: string
}
