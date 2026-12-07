import { computed, reactive, ref } from 'vue'
import { showActionSheet, showConfirm } from '@/shared/ui/feedback/composables/dialog'
import { getAiModel, createAiModel, updateAiModel, testAiModel, listAiModels } from '@/platform/assistant/model/api'
import type { AiModelSaveDTO } from '@/platform/assistant/model/types'
import {
  AI_PROVIDER_META,
  providerMeta,
  AI_PROTOCOL_KEYS,
  AI_PROTOCOL_META,
} from '@/platform/assistant/model/constants/aiProviders'

/** AI 模型接入表单的状态管理、校验与提交编排 */
export function useAiModelForm() {
  const loading = ref(false)
  const saving = ref(false)
  const testing = ref(false)
  const isCreate = ref(true)
  const hasKey = ref(false)
  /** 编辑的是否为当前默认模型：默认模型不允许在表单里直接取消默认 */
  const editIsDefault = ref(false)
  const modelId = ref(0)
  const fetchingModels = ref(false)
  /** 「获取模型」拉回来的模型列表，与内置推荐合并后展示 */
  const fetchedModels = ref<string[]>([])

  const form = reactive<{
    id?: number
    name: string
    provider: string
    protocol: string
    modelType: 'chat' | 'embedding'
    modelName: string
    baseUrl: string
    pathTemplate: string
    extraHeaders: string
    apiKey: string
    temperature: number
    maxTokens: number
    dimension?: number
    batchSize?: number
    systemPrompt: string
    isDefault: number
    status: number
    remark: string
  }>({
    id: undefined,
    name: '',
    provider: 'deepseek',
    protocol: 'openai',
    modelType: 'chat',
    modelName: AI_PROVIDER_META.deepseek.models[0],
    baseUrl: AI_PROVIDER_META.deepseek.baseUrl,
    pathTemplate: '',
    extraHeaders: '',
    apiKey: '',
    temperature: 0.7,
    maxTokens: 8192,
    dimension: undefined,
    batchSize: 16,
    systemPrompt: '',
    isDefault: 0,
    status: 1,
    remark: '',
  })

  /** 数字字段以文本双向绑定，保存时转换 */
  const temperatureText = ref('0.7')
  const maxTokensText = ref('8192')
  const dimensionText = ref('')
  const batchSizeText = ref('16')

  const namePlaceholder = computed(() => {
    return form.provider === 'custom'
      ? '如：公司网关'
      : `如：${providerMeta(form.provider).label} 官方`
  })

  const baseUrlPlaceholder = computed(() => {
    return form.provider === 'custom'
      ? '请输入接口地址'
      : `如：${providerMeta(form.provider).baseUrl || 'https://api.example.com/v1'}`
  })

  /** 切换模型类型：对齐 PC 端，向量模型统一走自定义 OpenAI 兼容端点 */
  function onSelectModelType(type: 'chat' | 'embedding') {
    if (form.modelType === type) return
    form.modelType = type
    if (type === 'embedding') {
      // 向量模型不需要选择对话供应商，统一走自定义接入
      form.provider = 'custom'
      form.protocol = 'openai'
      form.modelName = ''
      form.baseUrl = ''
      form.pathTemplate = ''
      if (!dimensionText.value) dimensionText.value = '1536'
      if (!batchSizeText.value) batchSizeText.value = '16'
      // 向量模型不参与对话，取消默认对话模型标记
      if (!editIsDefault.value) form.isDefault = 0
    } else if (form.provider === 'custom') {
      // 切回对话模型时恢复默认供应商，避免停留在自定义
      form.provider = 'deepseek'
    }
  }

  function onSelectProvider(provider: string) {
    if (form.provider === provider) return
    form.provider = provider
    const meta = providerMeta(provider)
    form.baseUrl = meta.baseUrl
    form.modelName = meta.models[0] || ''
    // 协议、路径模板、额外请求头只对「自定义」有意义，切换时重置避免串配置
    form.protocol = 'openai'
    form.pathTemplate = ''
    form.extraHeaders = ''
    // 拉取结果属于上一家供应商，切换后必须失效
    fetchedModels.value = []
  }

  async function pickProtocol() {
    const items = AI_PROTOCOL_KEYS.map((k) => ({ label: AI_PROTOCOL_META[k].label }))
    let index: number
    try {
      index = await showActionSheet({ title: '接入协议', items })
    } catch {
      return
    }
    const protocol = AI_PROTOCOL_KEYS[index]
    if (!protocol) return
    form.protocol = protocol
    // 协议只决定请求体格式，地址由用户维护：为空时回填供应商默认地址
    if (!form.baseUrl.trim()) {
      form.baseUrl = providerMeta(form.provider).baseUrl
    }
  }

  async function inputModelName() {
    const { confirmed, content } = await showConfirm({
      title: '手动输入模型名称',
      content: '',
      editable: true,
      placeholderText: '如：deepseek-chat',
      inputValue: form.modelName,
      confirmText: '确定',
    })
    if (confirmed && content?.trim()) {
      form.modelName = content.trim()
    }
  }

  /** 模型选择：首项「从接口获取模型」，中间为已拉取与内置模型，末项手动输入 */
  async function openModelSheet() {
    if (fetchingModels.value) return
    const preset = providerMeta(form.provider).models
    const models = Array.from(new Set([...fetchedModels.value, ...preset].filter(Boolean)))
    const items = [
      { label: '从接口获取模型' },
      ...models.map((label) => ({ label })),
      { label: '手动输入' },
    ]
    let index: number
    try {
      index = await showActionSheet({ title: '模型名称', items })
    } catch {
      return
    }
    if (index === 0) {
      await handleFetchModels()
      return
    }
    if (index === items.length - 1) {
      await inputModelName()
      return
    }
    form.modelName = models[index - 1]
  }

  /** 拉取供应商可用模型：编辑时 Key 留空会自动沿用库中已保存的密钥 */
  async function handleFetchModels() {
    if (!form.baseUrl.trim()) {
      uni.showToast({ title: '请先填写接口地址', icon: 'none' })
      return
    }
    if (isCreate.value && !form.apiKey.trim()) {
      uni.showToast({ title: '请先填写 API Key', icon: 'none' })
      return
    }
    if (fetchingModels.value) return
    fetchingModels.value = true
    try {
      const res = await listAiModels({
        id: form.id,
        provider: form.provider,
        protocol: form.protocol,
        baseUrl: form.baseUrl.trim(),
        pathTemplate: form.pathTemplate.trim(),
        extraHeaders: form.extraHeaders.trim(),
        apiKey: form.apiKey || undefined,
      })
      const models = (res.data || []).filter((item) => !!item)
      if (models.length === 0) {
        uni.showToast({ title: '接口未返回可用模型，请手动输入', icon: 'none' })
        return
      }
      fetchedModels.value = models
    } finally {
      fetchingModels.value = false
    }
    uni.showToast({ title: `获取到 ${fetchedModels.value.length} 个模型`, icon: 'none' })
    // 拉取完成后立即弹出列表，省去用户再点一次
    await openModelSheet()
  }

  function onDefaultChange(e: { detail: { value: boolean } }) {
    if (editIsDefault.value && !e.detail.value) {
      uni.showToast({ title: '默认模型需先将其他模型设为默认', icon: 'none' })
      return
    }
    form.isDefault = e.detail.value ? 1 : 0
  }

  function onStatusChange(e: { detail: { value: boolean } }) {
    form.status = e.detail.value ? 1 : 0
  }

  function validate(): string | null {
    if (!form.name.trim()) return '请输入配置名称'
    if (!form.modelName.trim()) return '请选择或输入模型名称'
    if (!form.baseUrl.trim()) return '请输入接口地址'
    // 新增时云厂商必须填写密钥；编辑时留空表示沿用已保存密钥；自定义供应商允许免鉴权（如本地 Ollama）
    if (isCreate.value && !form.apiKey.trim()) return '请输入 API Key'
    if (form.modelType === 'embedding') {
      const dim = Number(dimensionText.value)
      if (!Number.isInteger(dim) || dim < 1 || dim > 8192) return '向量维度需在 1 ~ 8192 之间'
      const batch = batchSizeText.value ? Number(batchSizeText.value) : 16
      if (!Number.isInteger(batch) || batch < 1 || batch > 128) return '批量大小需在 1 ~ 128 之间'
      return null
    }
    const t = Number(temperatureText.value)
    if (Number.isNaN(t) || t < 0 || t > 2) return '温度需在 0 ~ 2 之间'
    const mt = Number(maxTokensText.value)
    if (!Number.isInteger(mt) || mt < 128 || mt > 32768) return '最大 Tokens 需在 128 ~ 32768 之间'
    return null
  }

  function buildPayload(): AiModelSaveDTO {
    const isEmbedding = form.modelType === 'embedding'
    return {
      id: form.id,
      name: form.name.trim(),
      provider: form.provider,
      protocol: form.protocol,
      modelType: form.modelType,
      modelName: form.modelName.trim(),
      baseUrl: form.baseUrl.trim(),
      pathTemplate: form.pathTemplate.trim(),
      extraHeaders: form.extraHeaders.trim(),
      apiKey: form.apiKey || undefined,
      temperature: isEmbedding ? undefined : Number(temperatureText.value),
      maxTokens: isEmbedding ? undefined : Number(maxTokensText.value),
      dimension: isEmbedding ? Number(dimensionText.value) : undefined,
      batchSize: isEmbedding ? Number(batchSizeText.value) || 16 : undefined,
      systemPrompt: isEmbedding ? undefined : form.systemPrompt,
      isDefault: form.isDefault,
      status: form.status,
      remark: form.remark,
    }
  }

  async function handleSave() {
    const err = validate()
    if (err) {
      uni.showToast({ title: err, icon: 'none' })
      return
    }
    saving.value = true
    try {
      if (isCreate.value) {
        await createAiModel(buildPayload())
        uni.showToast({ title: '已创建', icon: 'success' })
      } else {
        await updateAiModel(buildPayload())
        uni.showToast({ title: '已保存', icon: 'success' })
      }
      setTimeout(() => uni.navigateBack(), 600)
    } finally {
      saving.value = false
    }
  }

  async function handleTest() {
    const err = validate()
    if (err) {
      uni.showToast({ title: err, icon: 'none' })
      return
    }
    testing.value = true
    try {
      const res = await testAiModel({
        id: form.id,
        provider: form.provider,
        protocol: form.protocol,
        modelName: form.modelName.trim(),
        baseUrl: form.baseUrl.trim(),
        pathTemplate: form.pathTemplate.trim(),
        extraHeaders: form.extraHeaders.trim(),
        apiKey: form.apiKey || undefined,
      })
      uni.showToast({ title: `连接正常 ${res.data}ms`, icon: 'success' })
    } finally {
      testing.value = false
    }
  }

  async function load(id: number) {
    loading.value = true
    try {
      const res = await getAiModel(id)
      const data = res.data
      if (!data) return
      Object.assign(form, {
        id: data.id,
        name: data.name,
        provider: data.provider,
        protocol: data.protocol || 'openai',
        modelType: data.modelType === 'embedding' ? 'embedding' : 'chat',
        modelName: data.modelName,
        baseUrl: data.baseUrl,
        pathTemplate: data.pathTemplate || '',
        extraHeaders: data.extraHeaders || '',
        apiKey: '',
        dimension: data.dimension ?? undefined,
        batchSize: data.batchSize ?? 16,
        systemPrompt: data.systemPrompt || '',
        isDefault: data.isDefault ?? 0,
        status: data.status ?? 1,
        remark: data.remark || '',
      })
      editIsDefault.value = data.isDefault === 1
      temperatureText.value = String(data.temperature ?? 0.7)
      maxTokensText.value = String(data.maxTokens ?? 8192)
      dimensionText.value = data.dimension != null ? String(data.dimension) : ''
      batchSizeText.value = String(data.batchSize ?? 16)
      hasKey.value = !!data.hasApiKey
    } finally {
      loading.value = false
    }
  }

  /** 根据路由入参初始化新增或编辑模式 */
  function initFromOptions(options?: Record<string, unknown>) {
    if (options?.mode === 'create') {
      isCreate.value = true
      return
    }
    modelId.value = Number(options?.id)
    if (modelId.value) {
      isCreate.value = false
      void load(modelId.value)
    }
  }

  return {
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
  }
}
