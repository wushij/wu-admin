<template>
  <view
    class="auth-input-field"
    :class="[
      customClass,
      {
        'auth-input-field--password': password && showToggle,
        'is-focused': focused,
      },
    ]"
  >
    <view v-if="icon" class="auth-input-field__prefix">
      <IconFont v-if="icon !== 'key'" :name="icon" :size="iconSize" :color="resolvedIconColor" />
      <image
        v-else
        class="auth-input-field__key-icon"
        src="/static/icons/auth-key.svg"
        mode="aspectFit"
      />
    </view>
    <input
      ref="inputCompRef"
      :value="modelValue"
      class="auth-input-field__control"
      :class="{ 'auth-input-field__control--masked': useMask && !visible && !!modelValue }"
      :password="useNativePassword && !visible"
      :type="resolvedInputType"
      :placeholder="placeholder"
      placeholder-style="color: rgba(148, 163, 184, 0.74)"
      :maxlength="maxlength"
      @input="onInput"
      @focus="onFocus"
      @blur="onBlur"
    />
    <view
      v-if="password && showToggle"
      class="auth-input-field__toggle"
      @tap.stop="toggleVisible"
    >
      <PasswordEyeIcon :slashed="visible" />
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import IconFont from '@/shared/ui/icons/IconFont.vue'
import PasswordEyeIcon from '@/shared/ui/forms/PasswordEyeIcon.vue'
import type { IconName } from '@/shared/ui/icons/iconfont'

export type AuthInputIcon = IconName | 'key'

let isH5 = false
// #ifdef H5
isH5 = true
// #endif

const props = withDefaults(
  defineProps<{
    modelValue?: string
    placeholder?: string
    icon?: AuthInputIcon
    password?: boolean
    showToggle?: boolean
    type?: 'text' | 'number' | 'digit'
    maxlength?: number
    name?: string
    autocomplete?: string
    customClass?: string
    iconSize?: number
    toggleSize?: number
    iconColor?: string
  }>(),
  {
    modelValue: '',
    placeholder: '',
    password: false,
    showToggle: true,
    type: 'text',
    maxlength: 50,
    name: '',
    autocomplete: '',
    customClass: '',
    iconSize: 34,
    toggleSize: 36,
    iconColor: '',
  },
)

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()

const visible = ref(false)
const focused = ref(false)
const inputCompRef = ref<{ $el?: HTMLElement } | HTMLElement | null>(null)

const resolvedIconColor = computed(() => {
  if (props.iconColor) return props.iconColor
  return focused.value ? '#f8fafc' : 'rgba(226, 232, 240, 0.85)'
})

// H5 端密码隐藏态始终开启原生 password 掩码，使浏览器密码管理器识别为 <input type="password"> 并支持快捷填充；
// 小程序/App 端维持「非空才启掩码」以规避原生预填与 modelValue 不同步问题。
const useMask = computed(() => false)
const useNativePassword = computed(
  () => props.password && !visible.value && (isH5 || !!props.modelValue),
)

const resolvedInputType = computed(() => {
  if (!props.password) return props.type
  return 'text'
})

// #ifdef H5
let boundNativeInput: HTMLInputElement | null = null
let autofillCheckTimer: ReturnType<typeof setTimeout> | null = null

function resolveH5NativeInput(): HTMLInputElement | null {
  const host = inputCompRef.value
  if (!host) return null
  const el = host instanceof HTMLElement ? host : host.$el
  if (!el) return null
  return el instanceof HTMLInputElement ? el : el.querySelector('input')
}

function handleNativeChange() {
  if (!boundNativeInput) return
  const val = boundNativeInput.value
  if (val !== props.modelValue) {
    emit('update:modelValue', val)
  }
}

function handleNativeAnimationStart(e: AnimationEvent) {
  if (!boundNativeInput || !e.animationName.startsWith('auth-autofill-on')) return
  const syncValue = () => {
    if (!boundNativeInput) return
    const val = boundNativeInput.value
    if (val && val !== props.modelValue) {
      emit('update:modelValue', val)
    }
  }
  syncValue()
  setTimeout(syncValue, 50)
}

function syncH5NativeInputAttrs() {
  if (!isH5) return
  const nativeInput = resolveH5NativeInput()
  if (!nativeInput) return

  const resolvedAutocomplete = props.autocomplete || (props.password ? 'new-password' : 'off')
  nativeInput.setAttribute('autocomplete', resolvedAutocomplete)
  if (props.name) {
    nativeInput.setAttribute('name', props.name)
  } else {
    nativeInput.removeAttribute('name')
  }

  if (boundNativeInput !== nativeInput) {
    if (boundNativeInput) {
      boundNativeInput.removeEventListener('change', handleNativeChange)
      boundNativeInput.removeEventListener('animationstart', handleNativeAnimationStart)
    }
    boundNativeInput = nativeInput
    boundNativeInput.addEventListener('change', handleNativeChange)
    boundNativeInput.addEventListener('animationstart', handleNativeAnimationStart)
  }
}

onMounted(() => {
  void nextTick(() => {
    syncH5NativeInputAttrs()
    // 兼容部分浏览器/异步组件挂载延迟及初始渲染静默自动填充场景
    autofillCheckTimer = setTimeout(() => {
      autofillCheckTimer = null
      syncH5NativeInputAttrs()
      const nativeInput = resolveH5NativeInput()
      if (nativeInput && nativeInput.value && nativeInput.value !== props.modelValue) {
        emit('update:modelValue', nativeInput.value)
      }
    }, 150)
  })
})

watch(
  () => [props.name, props.autocomplete, props.password, visible.value],
  () => {
    void nextTick(syncH5NativeInputAttrs)
  },
)

onUnmounted(() => {
  if (autofillCheckTimer) {
    clearTimeout(autofillCheckTimer)
    autofillCheckTimer = null
  }
  if (boundNativeInput) {
    boundNativeInput.removeEventListener('change', handleNativeChange)
    boundNativeInput.removeEventListener('animationstart', handleNativeAnimationStart)
    boundNativeInput = null
  }
})
// #endif

function toggleVisible() {
  visible.value = !visible.value
}

function readInputValue(e: { detail?: { value?: string } }): string {
  return e.detail?.value ?? ''
}

function onInput(e: { detail: { value: string } }) {
  emit('update:modelValue', readInputValue(e))
}

function onFocus() {
  focused.value = true
  // #ifdef H5
  syncH5NativeInputAttrs()
  // #endif
}

function onBlur(e: { detail: { value: string } }) {
  focused.value = false
  if (isH5) {
    const val = readInputValue(e)
    if (val && val !== props.modelValue) {
      emit('update:modelValue', val)
    }
    return
  }
  if (!props.password) return
  const value = readInputValue(e)
  // 预填密码时 native 可能返回空，勿覆盖已有 modelValue
  if (!value && props.modelValue) return
  if (value !== props.modelValue) {
    emit('update:modelValue', value)
  }
}
</script>

<style lang="scss" scoped>
.auth-input-field {
  position: relative;
  display: flex;
  align-items: center;
  height: 92rpx;
  border-radius: 9999rpx;
  background-color: rgba(255, 255, 255, 0.1);
  backdrop-filter: blur(12px);
  -webkit-backdrop-filter: blur(12px);
  border: 1px solid rgba(255, 255, 255, 0.16);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.12);
  transition:
    background-color 0.2s ease,
    border-color 0.2s ease,
    box-shadow 0.2s ease;

  &.is-focused {
    background-color: rgba(255, 255, 255, 0.16);
    border-color: rgba(186, 230, 253, 0.52);
    box-shadow:
      0 0 0 6rpx rgba(148, 163, 184, 0.16),
      inset 0 1px 0 rgba(255, 255, 255, 0.2);
  }
}

.auth-input-field__prefix {
  flex-shrink: 0;
  width: 78rpx;
  padding-left: 8rpx;
  display: flex;
  align-items: center;
  justify-content: center;
}

.auth-input-field__key-icon {
  width: 34rpx;
  height: 34rpx;
  opacity: 0.9;
}

.auth-input-field__control {
  flex: 1;
  min-width: 0;
  height: 100%;
  padding: 0 32rpx 0 0;
  font-size: 29rpx;
  color: #f8fafc;
  caret-color: #f8fafc;
  background: transparent;
}

/* H5 端 UniApp <input> 会包裹在 .uni-input-wrapper / .uni-input-input 内，必须叠加父类高权重压住 reset.scss 全局黑字设置 */
.auth-input-field .auth-input-field__control :deep(.uni-input-wrapper) {
  background: transparent !important;
}

.auth-input-field .auth-input-field__control :deep(.uni-input-input),
.auth-input-field .auth-input-field__control :deep(input) {
  color: #f8fafc !important;
  -webkit-text-fill-color: #f8fafc !important;
  caret-color: #f8fafc !important;
  font-size: 29rpx !important;
  background: transparent !important;
}

.auth-input-field .auth-input-field__control :deep(.uni-input-placeholder),
.auth-input-field .auth-input-field__control::placeholder {
  color: rgba(203, 213, 225, 0.72) !important;
  -webkit-text-fill-color: rgba(203, 213, 225, 0.72) !important;
  font-size: 27rpx !important;
}

.auth-input-field__prefix + .auth-input-field__control {
  padding-left: 0;
}

.auth-input-field__control--masked,
.auth-input-field__control--masked :deep(.uni-input-input) {
  -webkit-text-security: disc;
  text-security: disc;
}

.auth-input-field__toggle {
  flex-shrink: 0;
  width: 76rpx;
  padding-right: 6rpx;
  height: 100%;
  color: rgba(226, 232, 240, 0.78);
  display: flex;
  align-items: center;
  justify-content: center;
}

.auth-input-field__toggle :deep(.password-eye-icon) {
  width: 34rpx;
  height: 34rpx;
}

/* #ifdef H5 */
@keyframes auth-autofill-on {
  from {
    opacity: 0.999;
  }
  to {
    opacity: 1;
  }
}

/* 浏览器自动填充预览或静默填充时 UniApp 内部 state 可能未更新，直接隐藏假 placeholder 防止文字重叠 */
.auth-input-field__control :deep(.uni-input-wrapper:has(input:-webkit-autofill) .uni-input-placeholder),
.auth-input-field__control :deep(.uni-input-wrapper:has(input:autofill) .uni-input-placeholder),
.auth-input-field__control :deep(.uni-input-wrapper:has(.uni-input-input:-webkit-autofill) .uni-input-placeholder),
.auth-input-field__control :deep(.uni-input-wrapper:has(.uni-input-input:autofill) .uni-input-placeholder) {
  display: none !important;
  opacity: 0 !important;
}

.auth-input-field__control :deep(input:-webkit-autofill),
.auth-input-field__control :deep(input:-webkit-autofill:hover),
.auth-input-field__control :deep(input:-webkit-autofill:focus),
.auth-input-field__control :deep(.uni-input-input:-webkit-autofill),
.auth-input-field__control :deep(.uni-input-input:-webkit-autofill:hover),
.auth-input-field__control :deep(.uni-input-input:-webkit-autofill:focus),
.auth-input-field__control:-webkit-autofill,
.auth-input-field__control:-webkit-autofill:hover,
.auth-input-field__control:-webkit-autofill:focus {
  animation-name: auth-autofill-on;
  animation-duration: 0.01s;
  -webkit-text-fill-color: #f8fafc !important;
  caret-color: #f8fafc !important;
  -webkit-box-shadow: 0 0 0 1000px transparent inset !important;
  box-shadow: 0 0 0 1000px transparent inset !important;
  background-color: transparent !important;
  transition:
    background-color 99999s ease-in-out 0s,
    color 99999s ease-in-out 0s !important;
}

.auth-input-field--password .auth-input-field__control::-ms-reveal,
.auth-input-field--password .auth-input-field__control::-ms-clear {
  display: none !important;
  width: 0 !important;
  height: 0 !important;
}

.auth-input-field--password .auth-input-field__control::-webkit-credentials-auto-fill-button,
.auth-input-field--password .auth-input-field__control::-webkit-contacts-auto-fill-button,
.auth-input-field--password .auth-input-field__control::-webkit-textfield-decoration-container {
  display: none !important;
  visibility: hidden !important;
  pointer-events: none !important;
  width: 0 !important;
  height: 0 !important;
}
/* #endif */
</style>
