import { reactive } from 'vue'

/**
 * UniApp 全局风控人机挑战协调器（由 app/bootstrap 注入给 shared/http）。
 *
 * <p>当多个并发写请求同时命中后端 {@code X-Risk-Challenge: slide} 时，
 * 复用同一个进行中的滑块弹窗 Promise，避免重复弹出多个遮罩层。</p>
 */
export const riskChallengeState = reactive({
  visible: false,
})

let pendingPromise: Promise<string | null> | null = null
let pendingResolve: ((ticket: string | null) => void) | null = null

/** 请求用户完成一次风控滑块验证；通过返回一次性 ticket，取消返回 null */
export function requestRiskChallenge(): Promise<string | null> {
  if (pendingPromise) {
    return pendingPromise
  }
  pendingPromise = new Promise<string | null>((resolve) => {
    pendingResolve = resolve
    riskChallengeState.visible = true
  })
  return pendingPromise
}

/** 滑块验证成功回调：把后端签发的一次性 ticket 返回给挂起请求 */
export function resolveRiskChallenge(ticket: string): void {
  const resolve = pendingResolve
  pendingResolve = null
  pendingPromise = null
  riskChallengeState.visible = false
  resolve?.(ticket)
}

/** 用户主动取消或关闭滑块弹窗 */
export function cancelRiskChallenge(): void {
  const resolve = pendingResolve
  pendingResolve = null
  pendingPromise = null
  riskChallengeState.visible = false
  resolve?.(null)
}
