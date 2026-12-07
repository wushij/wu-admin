import { reactive, ref, watch } from 'vue'
import { getStorageConfig, testStorageConfig, updateStorageConfig } from '@/platform/config/settings/api'
import { scrubMaskedSecrets } from '@/platform/config/settings/utils/secret'
import { cloneConfig, STORAGE_FORM_DEFAULTS } from '@/platform/config/settings/utils/config-defaults'
import type {
  ConfigGroupCode,
  FileStorageConfig,
  StorageConfigDTO,
  StorageEngineType,
} from '@/platform/config/settings/types'

interface UseStorageConfigOptions {
  fileDraft: FileStorageConfig
  savedSnapshot: Record<ConfigGroupCode, unknown>
  secretConfigured: Record<string, boolean>
}

/** 文件存储引擎表单、状态同步、连通性测试与热重载保存 */
export function useStorageConfig({
  fileDraft,
  savedSnapshot,
  secretConfigured,
}: UseStorageConfigOptions) {
  const storageForm = reactive({ ...STORAGE_FORM_DEFAULTS })
  const storageEngine = ref<StorageEngineType>('local')
  const storageActiveType = ref<StorageEngineType>('local')
  const storageHealthy = ref(true)
  const storageLoading = ref(false)
  const storageSaving = ref(false)
  const storageTesting = ref(false)

  /** 把存储引擎表单同步回 file 配置分组，确保「保存全部」不会丢掉存储配置 */
  function syncStorageToFileDraft() {
    fileDraft.type = storageEngine.value
    fileDraft.localPath = storageForm.localPath
    fileDraft.localDomain = storageForm.localDomain
    fileDraft.minioDomain = storageForm.minioDomain
    fileDraft.minioEndpoint = storageForm.minioEndpoint
    fileDraft.minioAccessKey = storageForm.minioAccessKey
    if (storageForm.minioSecretKey) fileDraft.minioSecretKey = storageForm.minioSecretKey
    fileDraft.minioBucket = storageForm.minioBucket
    fileDraft.cosRegion = storageForm.cosRegion
    fileDraft.cosBucket = storageForm.cosBucket
    fileDraft.cosSecretId = storageForm.cosSecretId
    if (storageForm.cosSecretKey) fileDraft.cosSecretKey = storageForm.cosSecretKey
    fileDraft.cosDomain = storageForm.cosDomain
    fileDraft.ossEndpoint = storageForm.ossEndpoint
    fileDraft.ossBucket = storageForm.ossBucket
    fileDraft.ossAccessKeyId = storageForm.ossAccessKeyId
    if (storageForm.ossAccessKeySecret) fileDraft.ossAccessKeySecret = storageForm.ossAccessKeySecret
    fileDraft.ossDomain = storageForm.ossDomain
  }

  function buildStorageDto(): StorageConfigDTO {
    return {
      type: storageEngine.value,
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
      maxSizeMb: fileDraft.maxSizeMb,
      allowedExtensions: fileDraft.allowedExtensions,
    }
  }

  async function loadStorageConfig() {
    storageLoading.value = true
    try {
      const res = await getStorageConfig()
      const data = res.data
      if (!data) return
      Object.assign(storageForm, data)
      const cleanStorage = scrubMaskedSecrets(
        {
          minioEndpoint: data.minioEndpoint,
          minioAccessKey: data.minioAccessKey,
          cosSecretId: data.cosSecretId,
          ossAccessKeyId: data.ossAccessKeyId,
        },
        'file',
        secretConfigured,
      ) as Record<string, string | undefined>
      Object.assign(storageForm, cleanStorage)
      // 后端不会回传密钥明文，留空表示保持原密钥
      storageForm.minioSecretKey = ''
      storageForm.cosSecretKey = ''
      storageForm.ossAccessKeySecret = ''
      storageEngine.value = data.type || data.activeType || 'local'
      storageActiveType.value = data.activeType || data.type || 'local'
      storageHealthy.value = !!data.healthy
      syncStorageToFileDraft()
    } catch {
      /* 全局错误处理已提示 */
    } finally {
      storageLoading.value = false
    }
  }

  async function testStorageConnection() {
    storageTesting.value = true
    try {
      await testStorageConfig(buildStorageDto())
      uni.showToast({ title: '连通性测试通过', icon: 'success' })
      if (storageEngine.value === storageActiveType.value) {
        storageHealthy.value = true
      }
    } catch {
      if (storageEngine.value === storageActiveType.value) {
        storageHealthy.value = false
      }
    } finally {
      storageTesting.value = false
    }
  }

  async function saveStorageConfig() {
    storageSaving.value = true
    try {
      await updateStorageConfig(buildStorageDto())
      uni.showToast({ title: '存储引擎已保存并热切换', icon: 'success' })
      await loadStorageConfig()
      savedSnapshot.file = cloneConfig(fileDraft)
    } catch {
      /* 全局错误处理已提示 */
    } finally {
      storageSaving.value = false
    }
  }

  watch(
    () => ({ ...storageForm, selectedEngine: storageEngine.value }),
    () => syncStorageToFileDraft(),
    { deep: true },
  )

  return {
    storageForm,
    storageEngine,
    storageActiveType,
    storageHealthy,
    storageLoading,
    storageSaving,
    storageTesting,
    syncStorageToFileDraft,
    loadStorageConfig,
    testStorageConnection,
    saveStorageConfig,
  }
}
