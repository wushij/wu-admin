<template>
  <div class="storage-config-pane">
    <!-- 存储引擎选择网格 (4大引擎快速切换与状态监控) -->
    <div class="storage-engine-grid">
      <div
        v-for="eng in engineList"
        :key="eng.type"
        class="engine-card"
        :class="{
          selected: selectedEngine === eng.type,
          active: activeType === eng.type
        }"
        @click="canEdit && !savingStorage && !testingStorage && (selectedEngine = eng.type)"
      >
        <div class="engine-top">
          <div class="engine-icon-wrap" :class="eng.type">
            <el-icon><component :is="eng.icon" /></el-icon>
          </div>
          <div class="engine-status-tags">
            <el-tag v-if="activeType === eng.type" type="primary" size="small" effect="dark">
              当前生效
            </el-tag>
            <el-tag v-else type="info" size="small" effect="plain">
              待激活
            </el-tag>
          </div>
        </div>
        <div class="engine-title">{{ eng.name }}</div>
        <div class="engine-desc">{{ eng.desc }}</div>
      </div>
    </div>

    <!-- 选中存储引擎的参数配置表单 Card -->
    <el-card shadow="never" class="engine-param-card">
      <template #header>
        <div class="card-header-row">
          <div class="header-left">
            <el-icon class="header-icon"><Setting /></el-icon>
            <span class="card-title">{{ getEngineTitle(selectedEngine) }} 参数配置</span>
            <el-tag
              v-if="selectedEngine === activeType"
              :type="healthy ? 'success' : 'danger'"
              size="small"
              class="health-tag"
            >
              {{ healthy ? '连通正常' : '连通异常' }}
            </el-tag>
          </div>
          <div class="header-actions">
            <el-button
              v-if="selectedEngine !== activeType"
              type="warning"
              plain
              size="small"
              :disabled="!canEdit || savingStorage || testingStorage"
              @click="handleApplyCurrentEngine"
            >
              设为当前生效引擎
            </el-button>
            <el-button
              class="btn-ghost"
              size="small"
              :icon="Connection"
              :loading="testingStorage"
              :disabled="!canEdit || savingStorage"
              @click="handleTestConnection"
            >
              测试当前引擎连通性
            </el-button>
            <el-button
              type="primary"
              size="small"
              :icon="Check"
              :loading="savingStorage"
              :disabled="!canEdit || testingStorage"
              @click="handleSaveAndReload"
            >
              保存并热重载存储引擎
            </el-button>
          </div>
        </div>
      </template>

      <!-- 存储引擎配置：按引擎拆分字段组件，避免单文件膨胀 -->
      <LocalStorageFields
        v-if="selectedEngine === 'local'"
        :form="storageForm"
        :disabled="!canEdit || savingStorage || testingStorage"
      />
      <MinioFields
        v-if="selectedEngine === 'minio'"
        :form="storageForm"
        :disabled="!canEdit || savingStorage || testingStorage"
      />
      <CosFields
        v-if="selectedEngine === 'cos'"
        :form="storageForm"
        :disabled="!canEdit || savingStorage || testingStorage"
      />
      <OssFields
        v-if="selectedEngine === 'oss'"
        :form="storageForm"
        :disabled="!canEdit || savingStorage || testingStorage"
      />
    </el-card>

    <!-- 全局文件上传规格与格式限制 Card -->
    <el-card shadow="never" class="policy-card">
      <template #header>
        <div class="card-header-row">
          <div class="header-left">
            <el-icon class="header-icon"><Setting /></el-icon>
            <span class="card-title">文件上传规格与格式限制</span>
          </div>
        </div>
      </template>
      <el-form
        :disabled="!canEdit || savingStorage || testingStorage"
        label-width="140px"
        class="config-form"
        autocomplete="off"
        @submit.prevent
      >
        <el-form-item label="单文件上限">
          <el-input-number
            v-model="storageForm.maxSizeMb"
            :min="1"
            :max="platformMaxFileMb"
            controls-position="right"
            style="width: 160px"
          />
          <span class="unit">MB（平台统一单文件上传大小限制，最高 {{ platformMaxFileMb }} MB）</span>
        </el-form-item>
        <el-form-item label="允许扩展名">
          <el-input
            v-model="storageForm.allowedExtensions"
            type="textarea"
            :rows="3"
            placeholder="逗号分隔，例如：jpg,jpeg,png,gif,webp,pdf,doc,docx,zip"
          />
          <div class="form-tip">全系统文件上传白名单，留空表示允许常见常规格式，危险可执行扩展名将被底层拦截</div>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import LocalStorageFields from './storage/LocalStorageFields.vue'
import MinioFields from './storage/MinioFields.vue'
import CosFields from './storage/CosFields.vue'
import OssFields from './storage/OssFields.vue'
  /* eslint-disable vue/no-mutating-props -- TODO(debt-props): 搬迁完成后统一改为 emit/v-model */
import { ref, reactive, onMounted, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  FolderOpened,
  Coin,
  Cloudy,
  Platform,
  Setting,
  Connection,
  Check
} from '@element-plus/icons-vue'
import {
  getStorageConfig,
  updateStorageConfig,
  testStorageConfig
} from '@/platform/config/settings/api'
import { getErrorMessage, isErrorToastShown } from '@/shared/http/axiosError'
import type { ConfigGroupMap, StorageEngineType, StorageConfigDTO, StorageConfigVO } from '@/platform/config/settings/types'

const props = defineProps<{
  draft: ConfigGroupMap['file']
  canEdit: boolean
  platformMaxFileMb: number
}>()

const emit = defineEmits<{
  (e: 'storageLoaded'): void
}>()

const selectedEngine = ref<StorageEngineType>('local')
const activeType = ref<StorageEngineType>('local')
const healthy = ref<boolean>(true)
const savingStorage = ref(false)
const testingStorage = ref(false)

const engineList = [
  {
    type: 'local' as StorageEngineType,
    name: '本地磁盘存储',
    desc: '服务端本地目录高速读写，开发与单机部署首选',
    icon: FolderOpened
  },
  {
    type: 'minio' as StorageEngineType,
    name: 'MinIO 对象存储',
    desc: '私有化部署开源对象存储，兼容 S3 协议规范',
    icon: Coin
  },
  {
    type: 'cos' as StorageEngineType,
    name: '腾讯云 COS',
    desc: '腾讯云高可用对象存储，自带全球加速与 CDN',
    icon: Cloudy
  },
  {
    type: 'oss' as StorageEngineType,
    name: '阿里云 OSS',
    desc: '阿里云高可靠对象存储，企业级海量资源推荐',
    icon: Platform
  }
]

const storageForm = reactive<StorageConfigVO & { minioSecretKey?: string; cosSecretKey?: string; ossAccessKeySecret?: string }>({
  type: 'local',
  localPath: './data/uploads',
  localDomain: '',
  minioDomain: '',
  minioEndpoint: 'http://127.0.0.1:9000',
  minioAccessKey: '',
  minioSecretKey: '',
  minioBucket: 'wu-admin',
  minioSecretKeyConfigured: false,
  cosRegion: 'ap-guangzhou',
  cosBucket: '',
  cosSecretId: '',
  cosSecretKey: '',
  cosDomain: '',
  cosSecretKeyConfigured: false,
  ossEndpoint: 'oss-cn-hangzhou.aliyuncs.com',
  ossBucket: '',
  ossAccessKeyId: '',
  ossAccessKeySecret: '',
  ossDomain: '',
  ossAccessKeySecretConfigured: false,
  maxSizeMb: props.draft.maxSizeMb || 50,
  allowedExtensions: props.draft.allowedExtensions || 'jpg,jpeg,png,gif,webp',
  activeType: 'local',
  activeBucket: '',
  healthy: true
})

function getEngineTitle(type: StorageEngineType) {
  switch (type) {
    case 'local':
      return '本地磁盘存储 (Local)'
    case 'minio':
      return 'MinIO 私有化对象存储'
    case 'cos':
      return '腾讯云 COS 对象存储'
    case 'oss':
      return '阿里云 OSS 对象存储'
    default:
      return type
  }
}

async function loadConfig() {
  try {
    const res = await getStorageConfig()
    if (res?.data) {
      Object.assign(storageForm, res.data)
      storageForm.minioSecretKey = ''
      storageForm.cosSecretKey = ''
      storageForm.ossAccessKeySecret = ''
      activeType.value = res.data.activeType || 'local'
      selectedEngine.value = res.data.type || res.data.activeType || 'local'
      healthy.value = !!res.data.healthy

      // 同步回 props.draft
      syncToDraft()
      emit('storageLoaded')
    }
  } catch (e) {
    if (!isErrorToastShown(e)) {
      ElMessage.error(getErrorMessage(e) || '获取存储配置失败')
    }
  }
}

function syncToDraft() {
  props.draft.type = selectedEngine.value
  props.draft.localPath = storageForm.localPath
  props.draft.localDomain = storageForm.localDomain
  props.draft.minioDomain = storageForm.minioDomain
  props.draft.minioEndpoint = storageForm.minioEndpoint
  props.draft.minioAccessKey = storageForm.minioAccessKey
  if (storageForm.minioSecretKey) {
    props.draft.minioSecretKey = storageForm.minioSecretKey
  }
  props.draft.minioBucket = storageForm.minioBucket
  props.draft.cosRegion = storageForm.cosRegion
  props.draft.cosBucket = storageForm.cosBucket
  props.draft.cosSecretId = storageForm.cosSecretId
  if (storageForm.cosSecretKey) {
    props.draft.cosSecretKey = storageForm.cosSecretKey
  }
  props.draft.cosDomain = storageForm.cosDomain
  props.draft.ossEndpoint = storageForm.ossEndpoint
  props.draft.ossBucket = storageForm.ossBucket
  props.draft.ossAccessKeyId = storageForm.ossAccessKeyId
  if (storageForm.ossAccessKeySecret) {
    props.draft.ossAccessKeySecret = storageForm.ossAccessKeySecret
  }
  props.draft.ossDomain = storageForm.ossDomain
  props.draft.maxSizeMb = storageForm.maxSizeMb
  props.draft.allowedExtensions = storageForm.allowedExtensions
}

// 监听表单变更，实时同步回 draft，确保父组件全局保存时包含全部最新改动
watch(
  () => ({ ...storageForm, selectedEngine: selectedEngine.value }),
  () => {
    syncToDraft()
  },
  { deep: true }
)

function handleApplyCurrentEngine() {
  void handleSaveAndReload()
}

function buildDto(): StorageConfigDTO {
  return {
    type: selectedEngine.value,
    localPath: storageForm.localPath,
    localDomain: storageForm.localDomain,
    minioDomain: storageForm.minioDomain,
    minioEndpoint: storageForm.minioEndpoint,
    minioAccessKey: storageForm.minioAccessKey,
    minioSecretKey: storageForm.minioSecretKey,
    minioBucket: storageForm.minioBucket,
    cosRegion: storageForm.cosRegion,
    cosBucket: storageForm.cosBucket,
    cosSecretId: storageForm.cosSecretId,
    cosSecretKey: storageForm.cosSecretKey,
    cosDomain: storageForm.cosDomain,
    ossEndpoint: storageForm.ossEndpoint,
    ossBucket: storageForm.ossBucket,
    ossAccessKeyId: storageForm.ossAccessKeyId,
    ossAccessKeySecret: storageForm.ossAccessKeySecret,
    ossDomain: storageForm.ossDomain,
    maxSizeMb: storageForm.maxSizeMb,
    allowedExtensions: storageForm.allowedExtensions
  }
}

async function handleTestConnection() {
  testingStorage.value = true
  try {
    const dto = buildDto()
    await testStorageConfig(dto)
    ElMessage.success(`「${getEngineTitle(selectedEngine.value)}」连通性测试通过，存储服务可正常读写！`)
    if (selectedEngine.value === activeType.value) {
      healthy.value = true
    }
  } catch (e) {
    if (!isErrorToastShown(e)) {
      ElMessage.error(getErrorMessage(e) || '存储引擎连通性测试失败，请检查配置参数')
    }
    if (selectedEngine.value === activeType.value) {
      healthy.value = false
    }
  } finally {
    testingStorage.value = false
  }
}

async function handleSaveAndReload() {
  savingStorage.value = true
  try {
    const dto = buildDto()
    await updateStorageConfig(dto)
    ElMessage.success(`文件存储引擎已保存并成功热切换为「${getEngineTitle(selectedEngine.value)}」！`)
    await loadConfig()
  } catch (e) {
    if (!isErrorToastShown(e)) {
      ElMessage.error(getErrorMessage(e) || '保存并热重载存储配置失败')
    }
  } finally {
    savingStorage.value = false
  }
}

onMounted(() => {
  loadConfig()
})
</script>

<style scoped src="../../styles/file-config.css"></style>