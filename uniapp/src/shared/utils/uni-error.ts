/**
 * UniApp 原生 API 错误判定（跨分包共享）。
 *
 * 文件选择/下载等场景在用户主动取消时会抛出带 cancel 字样的错误，
 * 此类错误不应作为失败提示。
 */
export function isUserCancelError(err: unknown) {
  const msg = String((err as { errMsg?: string })?.errMsg || (err as Error)?.message || err || '')
  return /cancel/i.test(msg)
}
