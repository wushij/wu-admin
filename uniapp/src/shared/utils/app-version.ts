/** 统一写死的应用版本号（与 PC 端、后端保持同步） */
export const APP_VERSION = '2.0.0'

/** 获取应用版本号 */
export function getAppVersionName(): string {
  return APP_VERSION
}
