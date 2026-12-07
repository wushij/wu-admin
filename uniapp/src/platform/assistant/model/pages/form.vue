<template>
  <view class="module-form-page">
    <ModuleDarkHero
      :title="isCreate ? '新增模型' : '编辑模型'"
      :subtitle="isCreate ? '选择供应商并填写接入信息' : '修改接入信息，Key 留空表示不变'"
      icon="setting-o"
      theme="ai"
    />

    <ListLoading v-if="loading" />

    <template v-else>
      <view class="form-section card--elevated">
        <view class="form-section__head">
          <ModuleIcon icon="setting-o" theme="ai" size="sm" />
          <view class="form-section__intro">
            <text class="form-section__title">接入信息</text>
          </view>
        </view>

        <!-- 模型类型：药丸分段控件，对齐 EduMind PillSegmentedControl -->
        <view class="model-type-switch">
          <view
            class="model-type-option"
            :class="{ 'is-active': form.modelType === 'chat' }"
            @click="onSelectModelType('chat')"
          >
            <text class="model-type-option__label">对话模型</text>
          </view>
          <view
            class="model-type-option"
            :class="{ 'is-active': form.modelType === 'embedding' }"
            @click="onSelectModelType('embedding')"
          >
            <text class="model-type-option__label">向量模型</text>
          </view>
        </view>

        <!-- 供应商可视化快捷切换：向量模型统一走自定义接入，不展示对话供应商 -->
        <view v-if="form.modelType !== 'embedding'" class="provider-grid">
          <view
            v-for="k in AI_PROVIDER_KEYS"
            :key="k"
            class="provider-tile"
            :class="{ active: form.provider === k }"
            @click="onSelectProvider(k)"
          >
            <view class="provider-tile__icon-wrap" :style="{ background: providerMeta(k).bg }">
              <AiProviderIcon :provider="k" :size="20" />
            </view>
            <text class="provider-tile__label">{{ providerMeta(k).label }}</text>
          </view>
        </view>

        <view class="form-fields">
          <FormCell
            v-if="form.provider === 'custom'"
            label="接入协议"
            clickable
            boxed
            arrow
            @click="pickProtocol"
          >
            <text class="picker-value">{{ protocolMeta(form.protocol).label }}</text>
          </FormCell>
          <FormCell
            v-model="form.name"
            label="配置名称"
            editable
            boxed
            :placeholder="namePlaceholder"
          />
          <FormCell label="模型名称" clickable boxed @click="openModelSheet">
            <view class="model-value-row">
              <text class="model-value" :class="{ 'model-value--muted': !form.modelName }">
                {{ form.modelName || '选择或输入模型' }}
              </text>
              <text
                class="model-fetch-btn"
                :class="{ 'is-loading': fetchingModels }"
                @tap.stop="handleFetchModels"
              >
                {{ fetchingModels ? '获取中…' : '获取模型' }}
              </text>
            </view>
          </FormCell>
          <FormCell
            v-model="form.baseUrl"
            label="接口地址"
            editable
            boxed
            :placeholder="baseUrlPlaceholder"
          />
          <FormCell
            v-if="form.provider === 'custom'"
            v-model="form.pathTemplate"
            label="路径模板"
            editable
            boxed
            placeholder="留空按默认"
          />
          <FormCell
            v-if="form.provider === 'custom'"
            v-model="form.extraHeaders"
            label="额外请求头"
            editable
            boxed
            placeholder="可选 JSON"
          />
          <FormCell
            v-model="form.apiKey"
            :label="isCreate ? 'API Key *' : 'API Key'"
            editable
            password
            boxed
            :placeholder="!isCreate && hasKey ? '留空表示不修改' : '请输入 API Key'"
            last
          />
        </view>
      </view>

      <view class="form-section card--elevated">
        <view class="form-section__head">
          <ModuleIcon icon="chart-trending-o" theme="ai" size="sm" />
          <view class="form-section__intro">
            <text class="form-section__title">参数与状态</text>
          </view>
        </view>

        <view class="form-fields">
          <template v-if="form.modelType === 'embedding'">
            <FormCell
              v-model="dimensionText"
              label="向量维度 *"
              editable
              boxed
              input-type="number"
              placeholder="如 1024，须与模型输出维度一致"
            />
            <FormCell
              v-model="batchSizeText"
              label="批量大小"
              editable
              boxed
              input-type="number"
              placeholder="单次向量化条数，默认 16"
            />
          </template>
          <template v-else>
            <FormCell
              v-model="temperatureText"
              label="温度"
              editable
              boxed
              input-type="digit"
              placeholder="0 ~ 2，默认 0.7"
            />
            <FormCell
              v-model="maxTokensText"
              label="最大 Tokens"
              editable
              boxed
              input-type="number"
              placeholder="128 ~ 32768，默认 8192"
            />
          </template>
          <FormCell
            v-model="form.remark"
            label="备注"
            editable
            boxed
            placeholder="选填"
          />
          <view v-if="form.modelType === 'chat'" class="form-textarea-cell">
            <text class="form-textarea-cell__label">系统提示词</text>
            <textarea
              v-model="form.systemPrompt"
              class="form-textarea-cell__input"
              :maxlength="2000"
              placeholder="可选，留空使用内置人设"
            />
          </view>
          <FormCell label="设为默认" switch-cell>
            <switch
              :checked="form.isDefault === 1"
              color="#6366f1"
              :disabled="editIsDefault"
              @change="onDefaultChange"
            />
          </FormCell>
          <FormCell label="启用" switch-cell last>
            <switch :checked="form.status === 1" color="#6366f1" @change="onStatusChange" />
          </FormCell>
        </view>
      </view>

      <PageFooter>
        <button
          class="page-footer__btn page-footer__btn--primary-outline"
          :loading="testing"
          @click="handleTest"
        >
          测试连接
        </button>
        <button class="page-footer__btn" :loading="saving" @click="handleSave">
          {{ isCreate ? '创建' : '保存' }}
        </button>
      </PageFooter>
    </template>

    <AppDialogHost />
  </view>
</template>

<script setup lang="ts">
import { onLoad } from '@dcloudio/uni-app'
import ModuleDarkHero from '@/shared/ui/layout/ModuleDarkHero.vue'
import ModuleIcon from '@/shared/ui/icons/ModuleIcon.vue'
import ListLoading from '@/shared/ui/lists/ListLoading.vue'
import FormCell from '@/shared/ui/forms/FormCell.vue'
import PageFooter from '@/shared/ui/layout/PageFooter.vue'
import AppDialogHost from '@/shared/ui/feedback/AppDialogHost.vue'
import { AI_PROVIDER_KEYS, providerMeta, protocolMeta } from '@/platform/assistant/model/constants/aiProviders'
import AiProviderIcon from '@/platform/assistant/model/components/AiProviderIcon.vue'
import { useAiModelForm } from '@/platform/assistant/model/composables/useAiModelForm'

const {
  loading,
  saving,
  testing,
  isCreate,
  hasKey,
  editIsDefault,
  fetchingModels,
  form,
  temperatureText,
  maxTokensText,
  dimensionText,
  batchSizeText,
  namePlaceholder,
  baseUrlPlaceholder,
  onSelectModelType,
  onSelectProvider,
  pickProtocol,
  openModelSheet,
  handleFetchModels,
  onDefaultChange,
  onStatusChange,
  handleSave,
  handleTest,
  initFromOptions,
} = useAiModelForm()

onLoad((options) => {
  initFromOptions(options)
})
</script>

<style lang="scss" scoped>
@use '@/shared/styles/variables.scss' as *;
@use '@/shared/styles/common.scss' as *;
@use '@/shared/styles/module-form-page.scss' as *;

.provider-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 14rpx;
  margin: 12rpx 0 24rpx;
}

.form-textarea-cell {
  padding: 20rpx 32rpx;
  border-bottom: 1px solid $color-border-light;

  &__label {
    display: block;
    margin-bottom: 12rpx;
    font-size: $font-size-md;
    color: $color-text-primary;
  }

  &__input {
    width: 100%;
    min-height: 160rpx;
    padding: 16rpx 20rpx;
    box-sizing: border-box;
    font-size: $font-size-base;
    line-height: 1.6;
    color: $color-text-primary;
    background: $color-bg-card;
    border: 1px solid $color-border-light;
    border-radius: 16rpx;
  }
}

.provider-tile {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10rpx;
  padding: 16rpx 6rpx;
  border-radius: 18rpx;
  background: #f8fafc;
  border: 2rpx solid #e2e8f0;
  transition: transform $duration-fast $ease-out, background-color $duration-fast ease, border-color $duration-fast ease, box-shadow $duration-fast $ease-out;

  &:active {
    transform: scale(0.97);
  }

  &.active {
    background: rgba(79, 70, 229, 0.06);
    border-color: #4f46e5;
    box-shadow: 0 4rpx 12rpx rgba(79, 70, 229, 0.12);

    .provider-tile__label {
      color: #4f46e5;
      font-weight: 700;
    }
  }
}

.provider-tile__icon-wrap {
  width: 52rpx;
  height: 52rpx;
  border-radius: 14rpx;
  display: flex;
  align-items: center;
  justify-content: center;
}

.provider-tile__label {
  font-size: 22rpx;
  color: #475569;
  font-weight: 600;
  text-align: center;
  line-height: 1.2;
}

.model-value-row {
  display: flex;
  align-items: center;
  gap: 16rpx;
  width: 100%;
  min-height: 72rpx;
  padding: 0 12rpx 0 24rpx;
  border: 1px solid $color-border-light;
  border-radius: $radius-full;
  background: $color-bg-card;
  box-sizing: border-box;
}

.model-value {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: $font-size-base;
  color: $color-text-primary;
}

.model-value--muted {
  color: $color-text-placeholder;
}

.model-fetch-btn {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 56rpx;
  padding: 0 20rpx;
  border-radius: $radius-full;
  background: rgba(79, 70, 229, 0.08);
  color: #4f46e5;
  font-size: $font-size-sm;
  font-weight: 600;

  &:active {
    background: rgba(79, 70, 229, 0.16);
  }

  &.is-loading {
    opacity: 0.6;
  }
}

.picker-value-wrap {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 12rpx;
  min-height: 72rpx;
  padding: 0 24rpx;
  border: 1px solid $color-border-light;
  border-radius: $radius-full;
  background: $color-bg-card;
  box-sizing: border-box;

  :deep(.picker-value) {
    flex: 1;
    width: auto !important;
    min-height: auto !important;
    padding: 0 !important;
    border: none !important;
    background: transparent !important;
    line-height: 1.45 !important;
  }
}

/* ---------- 模型类型切换（药丸分段控件，对齐 EduMind） ---------- */
.model-type-switch {
  display: flex;
  gap: 4rpx;
  margin: 24rpx 0 0;
  padding: 6rpx;
  border: 1px solid $color-border-light;
  border-radius: $radius-full;
  background: $color-bg-muted;
  box-sizing: border-box;
}

.model-type-option {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 60rpx;
  padding: 0 16rpx;
  border-radius: $radius-full;
  background: transparent;
  transition:
    background-color $duration-fast ease,
    box-shadow $duration-fast ease;

  &.is-active {
    background: $color-bg-card;
    box-shadow: $shadow-card;
  }
}

.model-type-option__label {
  font-size: 25rpx;
  font-weight: 500;
  color: $color-text-secondary;
}

.model-type-option.is-active .model-type-option__label {
  color: $color-primary;
  font-weight: $font-weight-semibold;
}
</style>
