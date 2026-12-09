/**
 * platform/iam 公开 Facade。
 *
 * 跨模块仅允许经本文件引用（R1），禁止深导子域内部文件（R2）。
 * IAM 数据层已下沉 shared/iam，主包与各分包共享同一实现；
 * 本文件仅保留主包内的登录认证组件与共享层再导出。
 */
export { default as SliderCaptcha } from './auth/components/captcha/SliderCaptcha.vue'
export type { SliderVerifyPayload } from './shared/slider-captcha'
export { default as DictTag } from '@/shared/ui/data/DictTag.vue'
export * from '@/shared/iam'
