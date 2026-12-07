import { get, post } from '@/shared/http/client'
import type { SessionSignPayload } from '@/shared/security/security-config'
import type { RegisterForm } from '@/platform/iam/auth/types'
import type { SliderTrackEvent } from '@/platform/iam/shared/slider-captcha'

export interface CaptchaResult {
  uuid: string
  img?: string
  image?: string
}

export interface SliderChallengeResult {
  token: string
  /** 已挖出缺口的背景图（data:image/jpeg;base64） */
  background: string
  /** 缺口位置的拼图块（data:image/png;base64） */
  piece: string
  width: number
  height: number
  pieceSize: number
  pieceTop: number
  expireAt?: number
}

export interface SliderVerifyResult {
  /** 一次性验证票据，业务接口以 uuid 字段提交 */
  ticket: string
  expireAt?: number
}

export function getSliderChallenge(scene: string = 'login') {
  return get<SliderChallengeResult>('/auth/slider-challenge', { scene })
}

export function verifySlider(data: {
  token: string
  offsetX: number
  durationMs: number
  events: SliderTrackEvent[]
}) {
  return post<SliderVerifyResult>('/auth/slider-verify', data)
}

export function getCaptcha(scene: string = 'login') {
  return get<CaptchaResult>('/auth/captcha', { scene })
}

export function register(data: RegisterForm) {
  return post<unknown>('/auth/register', data)
}

export function sendSmsCode(phone: string, slider?: { uuid: string; code: string }) {
  const payload: { phone: string; uuid?: string; code?: string } = { phone }
  if (slider) {
    payload.uuid = slider.uuid
    payload.code = slider.code
  }
  return post<boolean>('/auth/sms-code', payload)
}

export function sendEmailCode(email: string, slider?: { uuid: string; code: string }) {
  const payload: { email: string; uuid?: string; code?: string } = { email }
  if (slider) {
    payload.uuid = slider.uuid
    payload.code = slider.code
  }
  return post<boolean>('/auth/email-code', payload)
}

export function sessionSignInit(clientId: string, captcha?: { uuid: string; code: string }) {
  let url = `/auth/session-sign-init?clientId=${encodeURIComponent(clientId)}`
  if (captcha?.uuid && captcha?.code) {
    url += `&uuid=${encodeURIComponent(captcha.uuid)}&code=${encodeURIComponent(captcha.code)}`
  }
  return post<SessionSignPayload>(url)
}

export interface ForgotPasswordCheckResult {
  maskedMobile: string
  minPasswordLength: number
}

export function checkForgotPassword(username: string) {
  return post<ForgotPasswordCheckResult>('/auth/forgot-password/check', { username })
}

export function sendForgotPasswordSmsCode(username: string, slider: { uuid: string; code: string }) {
  return post<boolean>('/auth/forgot-password/sms-code', { username, ...slider })
}

export function resetForgotPassword(data: {
  username: string
  smsCode: string
  newPassword: string
  confirmPassword: string
}) {
  return post<boolean>('/auth/forgot-password/reset', data)
}
