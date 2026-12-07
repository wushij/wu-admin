<template>
  <AppBottomSheet
    :visible="visible"
    :title="isEdit ? '编辑联网搜索引擎' : '新增联网搜索引擎'"
    :snap-points="[82, 95]"
    :initial-snap="0"
    @update:visible="emit('update:visible', $event)"
  >
    <view class="sheet-form">
      <!-- 供应商三列选择卡片（100% 对齐 PC 端官方图标） -->
      <view class="preset-block">
        <text class="preset-block__title">供应商</text>
        <view class="preset-grid">
          <view
            v-for="item in WEB_SEARCH_PROVIDER_OPTIONS"
            :key="item.value"
            class="preset-card"
            :class="{ 'preset-card--active': activeProviderKey === item.value }"
            @tap="applyProvider(item.value)"
          >
            <SearchProviderIcon :type="item.icon" :size="44" :bg="item.bg" />
            <text class="preset-card__label">{{ item.label }}</text>
          </view>
        </view>
      </view>

      <!-- 基础配置卡片 -->
      <view class="form-panel sheet-card">
        <view v-if="activeProviderKey === 'custom'" class="protocol-row">
          <text class="protocol-row__label">接入协议</text>
          <view class="protocol-pills">
            <view
              v-for="opt in ENGINE_PROTOCOL_OPTIONS"
              :key="opt.value"
              class="protocol-pill"
              :class="{ 'protocol-pill--active': form.protocol === opt.value }"
              @tap="handleProtocolChange(opt.value)"
            >
              <text>{{ opt.label }}</text>
            </view>
          </view>
        </view>
        <FormCell
          v-model="form.name"
          label="引擎名称"
          editable
          boxed
          :placeholder="activeProviderMeta.namePlaceholder"
        />
        <FormCell
          v-if="form.protocol === 'openai_search'"
          v-model="form.modelName"
          label="模型标识"
          editable
          boxed
          placeholder="如：qwen-plus / deepseek-chat"
        />
        <FormCell
          v-model="form.endpointUrl"
          label="接口地址"
          editable
          boxed
          :placeholder="activeProviderMeta.urlPlaceholder"
        />
        <FormCell
          v-model="form.apiKey"
          label="API Key"
          editable
          boxed
          password
          hide-toggle
          :placeholder="apiKeyPlaceholder"
        />
        <FormCell label="优先级" hint="越小越优先">
          <NumberStepper v-model="form.priority" :min="1" :max="999" :step="5" />
        </FormCell>
        <FormCell label="状态" switch-cell>
          <switch :checked="form.enabled" color="#4f46e5" @change="onEnabledChange" />
        </FormCell>
        <FormCell
          v-model="form.remark"
          label="备注"
          editable
          boxed
          placeholder="可选"
          last
        />
      </view>

      <!-- 高级参数（可折叠） -->
      <CollapsePanel v-model="advancedCollapse" name="advanced" title="高级请求与字段映射（可选）">
        <view class="form-panel form-panel--flat">
          <FormCell
            v-if="form.protocol === 'http_json'"
            label="请求方式"
            :value="form.httpMethod || 'POST'"
            clickable
            arrow
            @click="pickHttpMethod"
          />
          <FormCell v-model="form.authHeader" label="鉴权请求头" editable boxed placeholder="Authorization" />
          <FormCell v-model="form.authPrefix" label="鉴权前缀" editable boxed placeholder="Bearer " />
          <FormCell label="超时(毫秒)">
            <NumberStepper
              :model-value="form.timeoutMs ?? 15000"
              :min="3000"
              :max="60000"
              :step="1000"
              @update:model-value="form.timeoutMs = $event"
            />
          </FormCell>
          <template v-if="form.protocol === 'http_json'">
            <view class="sheet-textarea">
              <text class="sheet-textarea__label">请求体模板</text>
              <textarea
                v-model="form.requestTemplate"
                class="sheet-textarea__input"
                placeholder='{"query": "{{query}}", "limit": {{limit}}}'
              />
            </view>
            <FormCell v-model="form.itemsPath" label="结果路径" editable boxed placeholder="results" />
            <FormCell v-model="form.titleField" label="标题字段" editable boxed placeholder="title" />
            <FormCell v-model="form.urlField" label="链接字段" editable boxed placeholder="url" />
            <FormCell v-model="form.snippetField" label="摘要字段" editable boxed placeholder="content" last />
          </template>
          <view v-else class="sheet-textarea">
            <text class="sheet-textarea__label">扩展参数</text>
            <textarea
              v-model="form.extraBodyJson"
              class="sheet-textarea__input"
              placeholder='JSON 对象，如：{"enable_search": true}'
            />
          </view>
        </view>
      </CollapsePanel>

      <!-- 连通测试结果展示 -->
      <view v-if="testResult" class="test-result" :class="testResult.success ? 'test-result--ok' : 'test-result--err'">
        <view class="test-result__head">
          <StatusTag
            :label="testResult.success ? `连接正常 ${testResult.latencyMs}ms` : '连接未就绪'"
            :effect="testResult.success ? 'success' : 'warning'"
          />
          <text class="test-result__msg">{{ testResult.message }}</text>
        </view>
        <view v-if="testResult.results?.length" class="test-result__list">
          <view v-for="(hit, idx) in testResult.results.slice(0, 2)" :key="idx" class="test-result__item">
            <text class="test-result__title">{{ idx + 1 }}. {{ hit.title || hit.url }}</text>
            <text v-if="hit.snippet" class="test-result__snippet">{{ hit.snippet }}</text>
          </view>
        </view>
      </view>
    </view>

    <template #footer>
      <view class="sheet-footer">
        <button class="outline-btn outline-btn--primary sheet-btn" :disabled="testing" @tap="handleTestSearch">
          {{ testing ? '测试中...' : '测试连接' }}
        </button>
        <button class="outline-btn sheet-btn" @tap="closeSheet">取消</button>
        <button class="sheet-btn sheet-btn--primary" @tap="handleSubmit">保存</button>
      </view>
    </template>
  </AppBottomSheet>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import AppBottomSheet from '@/shared/ui/feedback/AppBottomSheet.vue'
import FormCell from '@/shared/ui/forms/FormCell.vue'
import NumberStepper from '@/shared/ui/forms/NumberStepper.vue'
import CollapsePanel from '@/shared/ui/primitives/CollapsePanel.vue'
import StatusTag from '@/shared/ui/primitives/StatusTag.vue'
import { showActionSheet } from '@/shared/ui/feedback/composables/dialog'
import SearchProviderIcon from './SearchProviderIcon.vue'
import {
  WEB_SEARCH_PROVIDER_OPTIONS,
  ENGINE_PROTOCOL_OPTIONS,
  createBlankSearchEngine,
  type SearchProviderKey,
} from './web-search-presets'
import { testCustomWebSearchEngine } from '../../api'
import { isMaskedSecret, secretPlaceholder } from '../../utils/secret'
import type { CustomWebSearchEngine, WebSearchTestResultVO } from '../../types'

const props = defineProps<{
  visible: boolean
  editingEngine: CustomWebSearchEngine | null
  defaultPriority: number
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  save: [engine: CustomWebSearchEngine]
}>()

const isEdit = computed(() => Boolean(props.editingEngine?.id))
const advancedCollapse = ref<string[]>([])
const testing = ref(false)
const testResult = ref<WebSearchTestResultVO | null>(null)
const secretConfigured = ref(false)

const form = reactive<CustomWebSearchEngine>(createBlankSearchEngine(props.defaultPriority))

const activeProviderKey = computed<SearchProviderKey>(() => {
  const p = (form.preset || '').toLowerCase()
  if (p === 'deepseek') return 'deepseek'
  if (p === 'tavily' || p === 'tavily_proxy') return 'tavily_proxy'
  return 'custom'
})

const activeProviderMeta = computed(
  () => WEB_SEARCH_PROVIDER_OPTIONS.find((item) => item.value === activeProviderKey.value) ?? WEB_SEARCH_PROVIDER_OPTIONS[2],
)

const apiKeyPlaceholder = computed(() =>
  secretPlaceholder(secretConfigured.value, ' API Key', '请输入 API Key'),
)

watch(
  () => props.visible,
  (open) => {
    if (!open) return
    testResult.value = null
    advancedCollapse.value = []
    const fresh = createBlankSearchEngine(props.defaultPriority)
    if (props.editingEngine) {
      Object.assign(form, fresh, JSON.parse(JSON.stringify(props.editingEngine)))
      if (isMaskedSecret(form.apiKey)) {
        form.apiKey = ''
        secretConfigured.value = true
      } else {
        secretConfigured.value = Boolean(props.editingEngine.id && !form.apiKey)
      }
    } else {
      Object.assign(form, fresh)
      secretConfigured.value = false
    }
  },
  { immediate: true },
)

function applyProvider(key: SearchProviderKey) {
  const option = WEB_SEARCH_PROVIDER_OPTIONS.find((item) => item.value === key)
  if (!option) return
  const preserve = {
    id: form.id,
    apiKey: form.apiKey,
    priority: form.priority,
    remark: form.remark,
  }
  Object.assign(form, createBlankSearchEngine(props.defaultPriority), option.defaults, preserve)
  testResult.value = null
}

function handleProtocolChange(protocol: string) {
  const next = protocol === 'openai_search' ? 'openai_search' : 'http_json'
  form.protocol = next
  if (next === 'http_json' && !form.itemsPath) {
    form.httpMethod = form.httpMethod || 'POST'
    form.itemsPath = 'results'
    form.titleField = 'title'
    form.urlField = 'url'
    form.snippetField = 'content'
  }
}

function onEnabledChange(e: { detail: { value: boolean } }) {
  form.enabled = Boolean(e.detail?.value)
}

async function pickHttpMethod() {
  const methods: Array<'POST' | 'GET'> = ['POST', 'GET']
  const idx = await showActionSheet({
    title: '请求方式',
    items: methods.map((m) => ({ label: m })),
  }).catch(() => -1)
  if (idx >= 0) {
    form.httpMethod = methods[idx]
  }
}

function validateForm(): string | null {
  if (!form.name?.trim()) return '请输入引擎名称'
  if (!form.endpointUrl?.trim()) return '请输入接口地址'
  if (form.extraBodyJson?.trim()) {
    try {
      const parsed = JSON.parse(form.extraBodyJson)
      if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
        return '扩展参数须为合法 JSON 对象'
      }
    } catch {
      return '扩展参数 JSON 格式有误'
    }
  }
  return null
}

async function handleTestSearch() {
  if (!form.endpointUrl?.trim()) {
    uni.showToast({ title: '请先填写接口地址', icon: 'none' })
    return
  }
  testing.value = true
  testResult.value = null
  try {
    const res = await testCustomWebSearchEngine({ ...form }, 'Spring Boot 最新特性')
    testResult.value = res.data
    if (res.data?.success) {
      uni.showToast({ title: `连接正常(${res.data.latencyMs}ms)`, icon: 'success' })
    }
  } catch (err) {
    const message = err instanceof Error ? err.message : '测试连接失败'
    testResult.value = {
      success: false,
      engineName: form.name || '',
      latencyMs: 0,
      message,
      results: [],
    }
  } finally {
    testing.value = false
  }
}

function handleSubmit() {
  const err = validateForm()
  if (err) {
    uni.showToast({ title: err, icon: 'none' })
    return
  }
  emit('save', JSON.parse(JSON.stringify(form)))
  emit('update:visible', false)
}

function closeSheet() {
  emit('update:visible', false)
}
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;

.sheet-form {
  display: flex;
  flex-direction: column;
  gap: 20rpx;
  padding-bottom: 12rpx;
}

.sheet-form :deep(.form-cell__label-wrap) {
  width: 152rpx;
  flex-shrink: 0;
}

.sheet-form :deep(.form-cell__hint) {
  display: block;
  margin-top: 4rpx;
  font-size: 20rpx;
  color: $color-text-secondary;
  line-height: 1.3;
  white-space: nowrap;
}

.preset-block__title {
  display: block;
  font-size: $font-size-xs;
  color: $color-text-secondary;
  margin-bottom: 12rpx;
}

.preset-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 14rpx;
}

.preset-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8rpx;
  padding: 16rpx 10rpx;
  border-radius: $radius-md;
  background: $color-bg-card;
  border: 1.5px solid $color-border-light;
  transition: border-color $duration-fast ease, background-color $duration-fast ease;
}

.preset-card--active {
  border-color: $color-primary;
  background: $color-primary-muted;
}

.preset-card__label {
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
}

.sheet-card {
  margin-bottom: 0;
}

.protocol-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  padding: 20rpx 24rpx;
  border-bottom: 1px solid $color-border-light;
}

.protocol-row__label {
  width: 152rpx;
  flex-shrink: 0;
  font-size: $font-size-sm;
  color: $color-text-primary;
}

.protocol-pills {
  display: flex;
  flex: 1;
  gap: 10rpx;
}

.protocol-pill {
  flex: 1;
  text-align: center;
  padding: 10rpx 8rpx;
  border-radius: $radius-full;
  font-size: 22rpx;
  color: $color-text-secondary;
  background: $color-bg-muted;
  border: 1px solid $color-border-light;
}

.protocol-pill--active {
  color: $color-primary;
  background: $color-primary-muted;
  border-color: rgba(79, 70, 229, 0.35);
  font-weight: $font-weight-semibold;
}

.sheet-textarea {
  padding: 18rpx 24rpx;
  border-bottom: 1px solid $color-border-light;
}

.sheet-textarea__label {
  display: block;
  margin-bottom: 10rpx;
  font-size: $font-size-sm;
  color: $color-text-primary;
  font-weight: 500;
}

.sheet-textarea__input {
  width: 100%;
  min-height: 120rpx;
  padding: 14rpx 16rpx;
  border-radius: $radius-md;
  background: $color-bg-muted;
  border: 1px solid $color-border-light;
  font-size: $font-size-xs;
  color: $color-text-primary;
  line-height: 1.5;
  box-sizing: border-box;
}

.test-result { padding: 18rpx 22rpx; border-radius: $radius-md; border: 1px solid $color-border-light; }
.test-result--ok { background: $color-success-bg; border-color: rgba(16, 185, 129, 0.28); }
.test-result--err { background: $color-warning-bg; border-color: rgba(245, 158, 11, 0.35); }
.test-result__head { display: flex; align-items: center; gap: 12rpx; flex-wrap: wrap; }
.test-result__msg { font-size: $font-size-xs; color: $color-text-primary; flex: 1; }
.test-result__list { margin-top: 12rpx; display: flex; flex-direction: column; gap: 10rpx; }
.test-result__item { padding: 12rpx 14rpx; border-radius: $radius-sm; background: rgba(255, 255, 255, 0.72); }
.test-result__title { display: block; font-size: $font-size-xs; font-weight: $font-weight-semibold; color: $color-text-primary; }
.test-result__snippet { display: block; margin-top: 4rpx; font-size: 22rpx; color: $color-text-secondary; line-height: 1.45; }

.sheet-footer {
  display: flex;
  align-items: center;
  gap: 14rpx;
}

.sheet-btn {
  flex: 1;
  height: 76rpx;
  line-height: 76rpx;
  font-size: $font-size-sm;
  font-weight: $font-weight-semibold;
  border-radius: $radius-full;
  margin: 0;
  padding: 0 16rpx;

  &::after {
    border: none;
  }
}

.sheet-btn--primary {
  flex: 1.15;
  border: none;
  color: $color-text-inverse;
  background: linear-gradient(135deg, $color-primary 0%, #6366f1 100%);
  box-shadow: $shadow-primary-btn;
}
</style>
