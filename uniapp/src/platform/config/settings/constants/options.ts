import type { StorageEngineType } from '@/platform/config/settings/types'

export interface StorageEngineOption {
  type: StorageEngineType
  name: string
  desc: string
}

export const STORAGE_ENGINE_OPTIONS: StorageEngineOption[] = [
  { type: 'local', name: '本地磁盘', desc: '服务端本地目录，单机部署首选' },
  { type: 'minio', name: 'MinIO', desc: '私有化 S3 兼容对象存储' },
  { type: 'cos', name: '腾讯云 COS', desc: '腾讯云高可用对象存储' },
  { type: 'oss', name: '阿里云 OSS', desc: '阿里云企业级对象存储' },
]

export function storageEngineLabel(type: StorageEngineType): string {
  return STORAGE_ENGINE_OPTIONS.find((item) => item.type === type)?.name || type
}

export const EMAIL_PROVIDER_OPTIONS = [
  { label: 'QQ 邮箱 (smtp.qq.com)', value: 'qq' },
  { label: '网易 163 邮箱 (smtp.163.com)', value: '163' },
  { label: 'Google Gmail (smtp.gmail.com)', value: 'gmail' },
  { label: '自定义 SMTP 服务器', value: 'custom' },
]

export const EMAIL_SECURITY_OPTIONS = [
  { label: 'SSL (推荐 465)', value: 'SSL' },
  { label: 'TLS (587)', value: 'TLS' },
  { label: 'STARTTLS', value: 'STARTTLS' },
  { label: '无加密 (25)', value: 'NONE' },
]

export const EMAIL_ENCODING_OPTIONS = [
  { label: 'UTF-8 (推荐通用编码)', value: 'UTF-8' },
  { label: 'GBK (简体中文扩展)', value: 'GBK' },
  { label: 'GB2312 (国标简体)', value: 'GB2312' },
  { label: 'ISO-8859-1 (西欧编码)', value: 'ISO-8859-1' },
]

export const ANSWER_SCOPE_OPTIONS = [
  { label: '聚焦本系统', value: 'focus' },
  { label: '开放问答', value: 'open' },
]
