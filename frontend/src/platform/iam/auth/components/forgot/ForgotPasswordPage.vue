<template>
  <div class="forgot-page-root">
    <AuthSplitLayout :title="sitePlatformName" :tagline="sitePlatformSubtitle">
      <div class="auth-form-wrapper">
        <div class="auth-glass-form">
          <header class="auth-form__head">
            <h2 class="auth-form__title">找回密码</h2>
            <p class="auth-form__sub">{{ stepSubtitle }}</p>
          </header>

          <div class="forgot-stepper" role="list" aria-label="找回密码步骤">
            <div
              v-for="item in steps"
              :key="item.no"
              role="listitem"
              class="forgot-stepper__item"
              :class="{
                'forgot-stepper__item--active': step === item.no,
                'forgot-stepper__item--done': step > item.no,
              }"
            >
              <div class="forgot-stepper__dot">
                <el-icon v-if="step > item.no" :size="14"><Check /></el-icon>
                <span v-else>{{ item.no }}</span>
              </div>
              <span class="forgot-stepper__label">{{ item.label }}</span>
            </div>
          </div>

          <InlineAlert
            v-if="!smsEnabled"
            type="warning"
            title="短信通道未启用"
            description="自助找回密码依赖短信验证，请联系系统管理员协助重置密码。"
            compact
            class="auth-inline-alert"
          />

          <el-form
            ref="formRef"
            :model="formData"
            size="large"
            class="form-container"
          >
            <Transition name="forgot-step" mode="out-in">
              <div v-if="step === 1" key="step-1">
                <el-form-item prop="username" class="form-item">
                  <el-input
                    v-model="formData.username"
                    name="username"
                    autocomplete="username"
                    placeholder="请输入需要找回密码的用户名"
                    maxlength="50"
                    clearable
                    class="form-input"
                    @keyup.enter="submitUsername"
                  >
                    <template #prefix><el-icon class="input-icon"><User /></el-icon></template>
                  </el-input>
                </el-form-item>

                <el-form-item class="form-item forgot-button-wrapper">
                  <div class="auth-magnetic-wrap">
                    <AuthSubmitButton
                      label="下一步"
                      loading-text="校验账号中…"
                      :loading="loading"
                      @click="submitUsername"
                    />
                  </div>
                </el-form-item>
              </div>

              <div v-else-if="step === 2" key="step-2">
                <div class="forgot-account-badge">
                  <div class="forgot-account-badge__info">
                    <div class="forgot-account-badge__icon">
                      <el-icon :size="16"><Iphone /></el-icon>
                    </div>
                    <div class="forgot-account-badge__text">
                      <span class="forgot-account-badge__phone">
                        {{ formData.username }} · {{ maskedMobile }}
                      </span>
                      <span class="forgot-account-badge__hint">验证码将发送至上述绑定手机号</span>
                    </div>
                  </div>
                  <button type="button" class="forgot-switch-btn" @click="backToStep(1)">
                    更换账号
                  </button>
                </div>

                <el-form-item prop="smsCode" class="form-item">
                  <div class="sms-code-row">
                    <el-input
                      v-model="formData.smsCode"
                      placeholder="请输入短信验证码"
                      maxlength="6"
                      autocomplete="one-time-code"
                      class="form-input sms-code-field"
                      @keyup.enter="submitSmsStep"
                    >
                      <template #prefix>
                        <el-icon class="input-icon">
                          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                            <path d="M12 3l7 3v5c0 4.5-3 8.4-7 10-4-1.6-7-5.5-7-10V6l7-3z" />
                            <path d="M9.2 12.2l2 2 3.8-4" />
                          </svg>
                        </el-icon>
                      </template>
                    </el-input>
                    <el-button
                      class="sms-send-btn"
                      :disabled="smsCountdown > 0 || sendingSms || !smsEnabled"
                      :loading="sendingSms"
                      @click="handleSendSms"
                    >
                      {{ smsCountdown > 0 ? `${smsCountdown}s` : '获取验证码' }}
                    </el-button>
                  </div>
                </el-form-item>

                <el-form-item class="form-item forgot-button-wrapper">
                  <div class="auth-magnetic-wrap">
                    <AuthSubmitButton
                      label="下一步"
                      @click="submitSmsStep"
                    />
                  </div>
                </el-form-item>
              </div>

              <div v-else key="step-3">
                <el-form-item prop="newPassword" class="form-item">
                  <el-input
                    v-model="formData.newPassword"
                    name="newPassword"
                    type="password"
                    autocomplete="new-password"
                    :placeholder="`请输入新密码（至少 ${minPwdLen} 位）`"
                    show-password
                    maxlength="50"
                    class="form-input"
                  >
                    <template #prefix><el-icon class="input-icon"><Lock /></el-icon></template>
                  </el-input>
                </el-form-item>

                <el-form-item prop="confirmPassword" class="form-item">
                  <el-input
                    v-model="formData.confirmPassword"
                    name="confirmPassword"
                    type="password"
                    autocomplete="new-password"
                    placeholder="请再次输入新密码"
                    show-password
                    maxlength="50"
                    class="form-input"
                    @keyup.enter="submitReset"
                  >
                    <template #prefix><el-icon class="input-icon"><Lock /></el-icon></template>
                  </el-input>
                </el-form-item>

                <div class="pwd-rule-tip">
                  <span>需至少 {{ minPwdLen }} 位字符，提交将采用国密加密传输</span>
                  <el-link type="primary" class="pwd-rule-tip__back" @click="backToStep(2)">
                    返回上一步
                  </el-link>
                </div>

                <el-form-item class="form-item forgot-button-wrapper">
                  <div class="auth-magnetic-wrap">
                    <AuthSubmitButton
                      label="完成重置"
                      loading-text="重置中…"
                      success-label="密码已重置"
                      :loading="loading"
                      :success="resetSuccess"
                      @click="submitReset"
                    />
                  </div>
                </el-form-item>
              </div>
            </Transition>
          </el-form>

          <div class="forgot-footer">
            <span>想起密码了？</span>
            <el-link type="primary" class="login-link" @click="goLogin">返回登录</el-link>
          </div>
        </div>
      </div>
    </AuthSplitLayout>

    <SliderCaptcha v-model:show="showSliderModal" scene="forgot" @success="onSliderSuccess" />
  </div>
</template>

<script setup lang="ts">
import { Check, Iphone, Lock, User } from '@element-plus/icons-vue'
import AuthSplitLayout from '@/platform/iam/auth/components/shell/AuthSplitLayout.vue'
import AuthSubmitButton from '@/platform/iam/auth/components/shell/AuthSubmitButton.vue'
import SliderCaptcha from '@/platform/iam/auth/components/captcha/SliderCaptcha.vue'
import InlineAlert from '@/shared/ui/primitives/InlineAlert.vue'
import { useForgotPasswordForm } from '../../composables/useForgotPasswordForm'

const steps = [
  { no: 1, label: '确认账号' },
  { no: 2, label: '手机验证' },
  { no: 3, label: '设置新密' },
] as const

const {
  sitePlatformName,
  sitePlatformSubtitle,
  smsEnabled,
  step,
  stepSubtitle,
  loading,
  resetSuccess,
  sendingSms,
  smsCountdown,
  showSliderModal,
  maskedMobile,
  minPwdLen,
  formRef,
  formData,
  submitUsername,
  handleSendSms,
  onSliderSuccess,
  submitSmsStep,
  backToStep,
  submitReset,
  goLogin,
} = useForgotPasswordForm()

defineExpose({ formRef })
</script>

<style scoped src="@/platform/iam/auth/styles/auth-glass-form.css"></style>
<style scoped src="../../styles/forgot-form.css"></style>
