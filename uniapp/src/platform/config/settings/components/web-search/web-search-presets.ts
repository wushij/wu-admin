import type { CustomWebSearchEngine } from '../../types'

export type SearchProviderKey = 'deepseek' | 'tavily_proxy' | 'custom'

export interface ProviderPresetOption {
  value: SearchProviderKey
  icon: 'deepseek' | 'tavily' | 'http'
  label: string
  bg: string
  namePlaceholder: string
  urlPlaceholder: string
  defaults: Partial<CustomWebSearchEngine>
}

export const WEB_SEARCH_PROVIDER_OPTIONS: ProviderPresetOption[] = [
  {
    value: 'deepseek',
    icon: 'deepseek',
    label: 'DeepSeek',
    bg: 'rgba(77, 107, 254, 0.12)',
    namePlaceholder: '如：DeepSeek 联网搜索',
    urlPlaceholder: 'https://api.deepseek.com/v1/tools/search',
    defaults: {
      name: 'DeepSeek 联网搜索',
      preset: 'deepseek',
      protocol: 'http_json',
      httpMethod: 'POST',
      endpointUrl: 'https://api.deepseek.com/v1/tools/search',
      authHeader: 'Authorization',
      authPrefix: 'Bearer ',
      requestTemplate: '{"query": "{{query}}", "count": {{limit}}}',
      itemsPath: 'results',
      titleField: 'title',
      urlField: 'url',
      snippetField: 'snippet',
      timeoutMs: 15000,
    },
  },
  {
    value: 'tavily_proxy',
    icon: 'tavily',
    label: 'Tavily',
    bg: 'rgba(16, 66, 255, 0.12)',
    namePlaceholder: '如：Tavily 搜索代理',
    urlPlaceholder: 'https://api.tavily.com/search',
    defaults: {
      name: 'Tavily 联网搜索',
      preset: 'tavily_proxy',
      protocol: 'http_json',
      httpMethod: 'POST',
      endpointUrl: 'https://api.tavily.com/search',
      authHeader: 'Authorization',
      authPrefix: 'Bearer ',
      requestTemplate: '{"query": "{{query}}", "max_results": {{limit}}, "search_depth": "basic"}',
      itemsPath: 'results',
      titleField: 'title',
      urlField: 'url',
      snippetField: 'content',
      timeoutMs: 15000,
    },
  },
  {
    value: 'custom',
    icon: 'http',
    label: '自定义',
    bg: 'rgba(100, 116, 139, 0.12)',
    namePlaceholder: '如：公司联网检索网关',
    urlPlaceholder: '公网 HTTPS/HTTP 接口地址',
    defaults: {
      name: '自定义联网网关',
      preset: 'custom',
      protocol: 'http_json',
      httpMethod: 'POST',
      endpointUrl: '',
      authHeader: 'Authorization',
      authPrefix: 'Bearer ',
      requestTemplate: '{"query": "{{query}}", "limit": {{limit}}}',
      itemsPath: 'results',
      titleField: 'title',
      urlField: 'url',
      snippetField: 'content',
      timeoutMs: 15000,
    },
  },
]

export const WEB_SEARCH_STRATEGY_OPTIONS = [
  { label: '自定义优先', value: 'custom_first' },
  { label: 'Tavily 优先', value: 'tavily_first' },
]

export const ENGINE_PROTOCOL_OPTIONS = [
  { label: '标准 HTTP JSON', value: 'http_json' },
  { label: 'OpenAI 联网对话', value: 'openai_search' },
]

export function createBlankSearchEngine(defaultPriority = 10): CustomWebSearchEngine {
  return {
    id: `ws-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
    name: 'DeepSeek 联网搜索',
    preset: 'deepseek',
    protocol: 'http_json',
    enabled: true,
    priority: defaultPriority || 10,
    endpointUrl: 'https://api.deepseek.com/v1/tools/search',
    httpMethod: 'POST',
    apiKey: '',
    authHeader: 'Authorization',
    authPrefix: 'Bearer ',
    modelName: '',
    extraBodyJson: '',
    requestTemplate: '{"query": "{{query}}", "count": {{limit}}}',
    itemsPath: 'results',
    titleField: 'title',
    urlField: 'url',
    snippetField: 'snippet',
    timeoutMs: 15000,
    remark: '',
  }
}
