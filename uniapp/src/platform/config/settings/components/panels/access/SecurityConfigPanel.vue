<template>
<!-- eslint-disable vue/no-mutating-props TODO(debt-props): 搬迁完成后专项 A 统一改为 defineModel/emit -->
<view class="config-security-wrap">
  <ConfigSectionCard title="前端安全">
    <view class="form-panel form-panel--flat">
      <FormCell
        label="禁止前端调试"
        hint="开启后将限制打开开发者工具，需刷新页面生效"
        switch-cell
        last
      >
        <switch :checked="securityDraft.disableDevtool" :disabled="!canEdit" @change="onSecuritySwitch('disableDevtool', $event)" />
      </FormCell>
    </view>
  </ConfigSectionCard>
  <ConfigSectionCard title="会话安全">
    <view class="form-panel form-panel--flat">
      <FormCell
        label="禁止多端同时在线"
        hint="开启后，同一账号再次登录会先踢掉之前的会话"
        switch-cell
        last
      >
        <switch :checked="forbidConcurrentLogin" :disabled="!canEdit" @change="onForbidConcurrentChange" />
      </FormCell>
    </view>
  </ConfigSectionCard>
  <ConfigSectionCard title="API 安全防线与防重放">
    <view class="form-panel form-panel--flat">
      <FormCell
        label="SM2 密码加密"
        hint="是否启用登录/注册/重置密码非对称加密传输（国密 SM2 椭圆公钥加密，默认开启）"
        switch-cell
      >
        <switch :checked="securityDraft.sm2EncryptEnabled ?? true" :disabled="!canEdit" @change="onSecuritySwitch('sm2EncryptEnabled', $event)" />
      </FormCell>
      <FormCell
        label="SM4 数据加密"
        hint="是否启用接口请求/响应数据加密（国密 SM4-GCM 认证加密，IV[12] + 密文 + Tag[16]）"
        switch-cell
      >
        <switch :checked="securityDraft.sm4EncryptEnabled" :disabled="!canEdit" @change="onSecuritySwitch('sm4EncryptEnabled', $event)" />
      </FormCell>
      <FormCell
        label="数字签名验签"
        hint="是否启用接口签名验签（国密 HMAC-SM3 高性能签名防篡改）"
        switch-cell
      >
        <switch :checked="securityDraft.sm2SignEnabled" :disabled="!canEdit" @change="onSecuritySwitch('sm2SignEnabled', $event)" />
      </FormCell>
      <FormCell
        label="时间戳校验"
        hint="校验请求时间，防止过期请求（5分钟时间窗口）"
        switch-cell
      >
        <switch :checked="securityDraft.timestampEnabled ?? true" :disabled="!canEdit" @change="onSecuritySwitch('timestampEnabled', $event)" />
      </FormCell>
      <FormCell
        label="Nonce 校验"
        hint="校验随机数，防止高频重放攻击（Redis 查重）"
        switch-cell
        last
      >
        <switch :checked="securityDraft.nonceEnabled ?? true" :disabled="!canEdit" @change="onSecuritySwitch('nonceEnabled', $event)" />
      </FormCell>
    </view>
  </ConfigSectionCard>
  <ConfigSectionCard title="国密加密体系">
    <view class="form-panel">
      <FormCell
        label="SM2 数字信封"
        hint="高危接口每请求临时密钥，关闭回退会话密钥"
        switch-cell
      >
        <view class="gm-switch-col">
          <switch :checked="securityDraft.sm2EnvelopeEnabled ?? true" :disabled="!canEdit" @change="onSecuritySwitch('sm2EnvelopeEnabled', $event)" />
          <StatusTag v-if="!sm2KeyReady" label="未检测到 SM2 公钥" effect="warning" />
        </view>
      </FormCell>
      <FormCell
        label="字段级加密"
        :hint="appStore.dbEncryptEnabled
          ? '手机号/邮箱 SM4 加密（已开启）'
          : '手机号/邮箱 SM4 加密（由服务端控制）'"
        switch-cell
      >
        <view class="gm-switch-col">
          <switch :checked="appStore.dbEncryptEnabled" :disabled="true" />
          <StatusTag
            :label="appStore.dbEncryptEnabled ? '已启用' : '未启用'"
            :effect="appStore.dbEncryptEnabled ? 'success' : 'default'"
          />
        </view>
      </FormCell>
      <FormCell
        label="盲索引检索"
        :hint="appStore.blindIndexEnabled
          ? 'HMAC-SM3 精确查询支持'
          : 'HMAC-SM3 精确查询（未配密钥）'"
        switch-cell
      >
        <view class="gm-switch-col">
          <switch :checked="appStore.blindIndexEnabled" :disabled="true" />
          <StatusTag v-if="!appStore.blindIndexEnabled" label="未配置密钥" effect="warning" />
        </view>
      </FormCell>
      <view class="gm-static-cell">
        <view class="gm-static-cell__top">
          <text class="gm-static-cell__label">口令哈希算法</text>
          <StatusTag label="PBKDF2-HMAC-SM3（15 万轮）" effect="success" />
        </view>
        <text class="gm-static-cell__hint">新口令用 PBKDF2-HMAC-SM3，存量登录静默升级</text>
      </view>
      <view class="gm-static-cell gm-static-cell--last">
        <view class="gm-static-cell__top">
          <text class="gm-static-cell__label">SM2 公钥版本</text>
          <StatusTag :label="`v${appStore.sm2KeyVersion}`" effect="default" />
        </view>
        <text class="gm-static-cell__hint">活跃公钥版本，轮换时保留历史私钥过渡</text>
      </view>
    </view>
  </ConfigSectionCard>
  <ConfigSectionCard title="行为风控与分级处置">
    <view class="form-panel form-panel--flat">
      <FormCell
        label="启用风控"
        hint="总开关，关闭即全部失效：不再累加风险分，已有的账号/IP 封禁、挑战、蜜罐封禁一并不再生效"
        switch-cell
      >
        <switch
          :checked="securityDraft.riskEnabled ?? true"
          :disabled="!canEdit"
          @change="onSecuritySwitch('riskEnabled', $event)"
        />
      </FormCell>
      <FormCell label="滑动窗口" :hint="inactive('分钟。只统计窗口内的事件，攻击停止后分数自动回落，默认 60', riskOff, RISK_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.riskWindowMinutes ?? 60"
          :min="5"
          :max="1440"
          :step="10"
          :disabled="!canEdit || riskOff"
          @update:model-value="securityDraft.riskWindowMinutes = $event"
        />
      </FormCell>
      <FormCell label="关注阈值" :hint="inactive('达到后记录事件便于回溯，默认 30', riskOff, RISK_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.riskNoticeScore ?? 30"
          :min="10"
          :max="2000"
          :step="10"
          :disabled="!canEdit || riskOff"
          @update:model-value="securityDraft.riskNoticeScore = $event"
        />
      </FormCell>
      <FormCell label="警告阈值" :hint="inactive('达到后按配置推送告警，默认 50', riskOff, RISK_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.riskWarnScore ?? 50"
          :min="10"
          :max="3000"
          :step="10"
          :disabled="!canEdit || riskOff"
          @update:model-value="securityDraft.riskWarnScore = $event"
        />
      </FormCell>
      <FormCell label="挑战阈值" :hint="inactive('达到后进入挑战档，默认 70', challengeOff, CHALLENGE_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.riskChallengeScore ?? 70"
          :min="20"
          :max="4000"
          :step="10"
          :disabled="!canEdit || challengeOff"
          @update:model-value="securityDraft.riskChallengeScore = $event"
        />
      </FormCell>
      <FormCell label="临时封禁阈值" :hint="inactive('风险分达到后临时封禁，默认 90', riskOff, RISK_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.riskBlockScore ?? 90"
          :min="20"
          :max="5000"
          :step="10"
          :disabled="!canEdit || riskOff"
          @update:model-value="securityDraft.riskBlockScore = $event"
        />
      </FormCell>
      <FormCell
        label="最高档阈值"
        :hint="inactive('风险分达到后按最高档封禁，必须依次高于前四个阈值，默认 120', riskOff, RISK_OFF_TEXT)"
      >
        <NumberStepper
          :model-value="securityDraft.riskBanScore ?? 120"
          :min="40"
          :max="10000"
          :step="10"
          :disabled="!canEdit || riskOff"
          @update:model-value="securityDraft.riskBanScore = $event"
        />
      </FormCell>
      <FormCell label="临时封禁时长" :hint="inactive('秒，默认 3600（1 小时）', riskOff, RISK_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.riskBlockSeconds ?? 3600"
          :min="60"
          :max="604800"
          :step="600"
          :disabled="!canEdit || riskOff"
          @update:model-value="securityDraft.riskBlockSeconds = $event"
        />
      </FormCell>
      <FormCell label="最高档封禁时长" :hint="inactive('秒，默认 86400（24 小时）', riskOff, RISK_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.riskBanSeconds ?? 86400"
          :min="60"
          :max="2592000"
          :step="3600"
          :disabled="!canEdit || riskOff"
          @update:model-value="securityDraft.riskBanSeconds = $event"
        />
      </FormCell>
      <FormCell
        label="启用挑战"
        :hint="inactive('开启后高风险主体发起写操作需先完成滑块验证（携带 X-Slider-Ticket 重放原请求），默认关闭', riskOff, RISK_OFF_TEXT)"
        switch-cell
      >
        <switch
          :checked="securityDraft.riskChallengeEnabled ?? false"
          :disabled="!canEdit || riskOff"
          @change="onSecuritySwitch('riskChallengeEnabled', $event)"
        />
      </FormCell>
      <FormCell label="行为识别" :hint="inactive('识别翻页遍历与批量导出行为', riskOff, RISK_OFF_TEXT)" switch-cell>
        <switch
          :checked="securityDraft.riskBehaviorEnabled ?? true"
          :disabled="!canEdit || riskOff"
          @change="onSecuritySwitch('riskBehaviorEnabled', $event)"
        />
      </FormCell>
      <FormCell label="翻页遍历阈值" :hint="inactive('60 秒内访问的不同页码数达到该值判定为遍历，默认 8', behaviorOff, BEHAVIOR_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.riskPageScanThreshold ?? 8"
          :min="3"
          :max="200"
          :step="1"
          :disabled="!canEdit || behaviorOff"
          @update:model-value="securityDraft.riskPageScanThreshold = $event"
        />
      </FormCell>
      <FormCell label="批量导出阈值" :hint="inactive('60 秒内导出/下载次数达到该值判定为批量拉取，默认 5', behaviorOff, BEHAVIOR_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.riskExportThreshold ?? 5"
          :min="2"
          :max="100"
          :step="1"
          :disabled="!canEdit || behaviorOff"
          @update:model-value="securityDraft.riskExportThreshold = $event"
        />
      </FormCell>
      <FormCell label="404 扫描阈值" :hint="inactive('60 秒内命中不同 404 路径数达到该值判定为目录扫描，默认 15', behaviorOff, BEHAVIOR_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.riskPathScanThreshold ?? 15"
          :min="5"
          :max="200"
          :step="1"
          :disabled="!canEdit || behaviorOff"
          @update:model-value="securityDraft.riskPathScanThreshold = $event"
        />
      </FormCell>
      <FormCell
        v-model="securityDraft.riskIpWhitelist"
        label="风控 IP 白名单"
        editable
        boxed
        :maxlength="2000"
        placeholder="如 10.0.0.0/8, 203.0.113.5"
        :hint="inactive('逗号或换行分隔，支持单个 IP 与 CIDR 网段；命中白名单免受风控拦截与限流', riskOff, RISK_OFF_TEXT)"
        :disabled="!canEdit || riskOff"
      />
      <FormCell
        v-model="securityDraft.riskCustomUaKeywords"
        label="自定义拦截 UA"
        editable
        boxed
        :maxlength="2000"
        placeholder="如 my-scraper, custom-bot"
        :hint="inactive('逗号分隔，不区分大小写，叠加在内置扫描器 UA 库之上', riskOff, RISK_OFF_TEXT)"
        :disabled="!canEdit || riskOff"
      />
      <FormCell
        v-model="securityDraft.riskAlertWebhook"
        label="告警 Webhook"
        editable
        boxed
        placeholder="https://..."
        :hint="inactive('达到警告、挑战或封禁档位时推送，自动适配钉钉/企微/飞书与通用 JSON；留空不推送', riskOff, RISK_OFF_TEXT)"
        :disabled="!canEdit || riskOff"
        last
      />
    </view>
  </ConfigSectionCard>
  <ConfigSectionCard title="蜜罐诱捕">
    <view class="form-panel form-panel--flat">
      <FormCell
        label="启用蜜罐"
        hint="开启后 /api/system/internal/ 及常见高危漏扫路径（/.env、/.git/config、/backup.sql、/druid 等）对匿名请求开放诱捕，命中即追加风险分并封禁来源（依赖风控总开关）"
        switch-cell
      >
        <switch
          :checked="securityDraft.honeypotEnabled ?? false"
          :disabled="!canEdit"
          @change="onSecuritySwitch('honeypotEnabled', $event)"
        />
      </FormCell>
      <FormCell label="命中风险分" :hint="inactive('每次命中追加的风险分，默认 80', honeypotRiskOff, HONEYPOT_RISK_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.honeypotRiskDelta ?? 80"
          :min="20"
          :max="500"
          :disabled="!canEdit || honeypotRiskOff"
          @update:model-value="securityDraft.honeypotRiskDelta = $event"
        />
      </FormCell>
      <FormCell label="封禁时长" :hint="inactive('命中后封禁来源 IP 的秒数，默认 86400（24 小时）', honeypotRiskOff, HONEYPOT_RISK_OFF_TEXT)">
        <NumberStepper
          :model-value="securityDraft.honeypotBlockSeconds ?? 86400"
          :min="60"
          :max="604800"
          :step="3600"
          :disabled="!canEdit || honeypotRiskOff"
          @update:model-value="securityDraft.honeypotBlockSeconds = $event"
        />
      </FormCell>
      <FormCell
        label="响应延迟"
        :hint="inactive('命中后随机延迟的上限（毫秒），用于消耗扫描器并发，默认 300', honeypotOff, HONEYPOT_OFF_TEXT)"
        last
      >
        <NumberStepper
          :model-value="securityDraft.honeypotTarpitMs ?? 300"
          :min="0"
          :max="3000"
          :step="100"
          :disabled="!canEdit || honeypotOff"
          @update:model-value="securityDraft.honeypotTarpitMs = $event"
        />
      </FormCell>
    </view>
  </ConfigSectionCard>
  <AppInlineAlert
    class="security-alert"
    text="保存全部后立即生效，建议保持时间戳与 Nonce 开启。"
  />
</view>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import ConfigSectionCard from '@/platform/config/settings/components/common/ConfigSectionCard.vue'
import FormCell from '@/shared/ui/forms/FormCell.vue'
import NumberStepper from '@/shared/ui/forms/NumberStepper.vue'
import AppInlineAlert from '@/shared/ui/feedback/AppInlineAlert.vue'
import StatusTag from '@/shared/ui/primitives/StatusTag.vue'
import { useAppStore } from '@/shared/site/app.store'
import { getSecurityConfig } from '@/shared/security/security-config'

import type { SecurityAdminConfig } from '@/platform/config/settings/types'

const props = defineProps<{
  securityDraft: SecurityAdminConfig
  canEdit: boolean
  forbidConcurrentLogin: boolean
  onSecuritySwitch: (key: keyof SecurityAdminConfig, e: { detail: { value: boolean } }) => void
  onForbidConcurrentChange: (e: { detail: { value: boolean } }) => void
}>()

const appStore = useAppStore()

// 结合版本号触发重新评估，保证刷新公钥配置后状态标签同步
const sm2KeyReady = computed(() => {
  void appStore.sm2KeyVersion
  return Boolean(getSecurityConfig().sm2PublicKey)
})

// 开关联动：上级开关关闭时，依赖它的配置项置灰并提示「当前不生效」，与 PC 端保持一致
const RISK_OFF_TEXT = '风控总开关已关闭'
const CHALLENGE_OFF_TEXT = '未启用挑战，不会拦截写操作'
const BEHAVIOR_OFF_TEXT = '行为识别或风控总开关已关闭'
const HONEYPOT_OFF_TEXT = '蜜罐已关闭'
const HONEYPOT_RISK_OFF_TEXT = '蜜罐或风控总开关已关闭'

const riskOff = computed(() => !(props.securityDraft.riskEnabled ?? true))
const challengeOff = computed(() => riskOff.value || !(props.securityDraft.riskChallengeEnabled ?? false))
const behaviorOff = computed(() => riskOff.value || !(props.securityDraft.riskBehaviorEnabled ?? true))
const honeypotOff = computed(() => !(props.securityDraft.honeypotEnabled ?? false))
const honeypotRiskOff = computed(() => honeypotOff.value || riskOff.value)

function inactive(hint: string, off: boolean, reason: string): string {
  return off ? `${hint}（当前不生效：${reason}）` : hint
}
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;

$config-label-width: 240rpx;
$config-label-width-rate: 280rpx;
$config-cell-gap: 20rpx;
$config-cell-padding-x: 24rpx;

.config-security-wrap {
  padding-bottom: 8rpx;
}

.config-security-wrap :deep(.form-cell__label-wrap) {
  width: $config-label-width-rate;
  flex: 1;
  min-width: 0;
}

.config-security-wrap :deep(.form-cell--switch) {
  align-items: flex-start;
}

.config-security-wrap :deep(.form-cell--switch .form-cell__body) {
  flex: none;
  padding-top: 6rpx;
}

.config-security-wrap :deep(.form-cell__hint) {
  display: block;
  margin-top: 8rpx;
  font-size: $font-size-xs;
  color: $color-text-secondary;
  line-height: 1.5;
  white-space: normal;
}

.gm-switch-col {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 10rpx;
}

.gm-static-cell {
  padding: 24rpx 28rpx;
  border-bottom: 1rpx solid $color-border-light;
}

.gm-static-cell--last {
  border-bottom: none;
}

.gm-static-cell__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
}

.gm-static-cell__label {
  font-size: $font-size-base;
  color: $color-text-primary;
  font-weight: 500;
  flex-shrink: 0;
}

.gm-static-cell__hint {
  display: block;
  margin-top: 8rpx;
  font-size: $font-size-xs;
  color: $color-text-secondary;
  line-height: 1.5;
}

.security-alert {
  margin-top: 8rpx;
}
</style>
