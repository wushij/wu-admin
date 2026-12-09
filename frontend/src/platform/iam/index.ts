/**
 * iam 模块公开出口（跨模块只允许导入本文件）。
 *
 * <p>导出字典组件/组合式函数/常量与最小只读查询 Facade，供 app、support、messaging、
 * config、workorder 复用。</p>
 */
export { default as DictSelect } from './dict/components/DictSelect.vue'
export { default as DictTag } from './dict/components/DictTag.vue'
export { default as SliderCaptcha } from './auth/components/captcha/SliderCaptcha.vue'
export { useDict, preloadDicts, getDictDefaultValue } from './dict/composables/useDict'
export { DICT_TYPE, COMMON_DICT_TYPES } from './dict/constants/dict'

export { getUserList } from './user/api'
export type { UserVO } from './user/api'
export { getRoleList } from './role/api'
export type { RoleVO } from './role/api'
export { getDeptTree } from './org/api/dept'
export type { DeptVO } from './org/api/dept'
export { listDictType } from './dict/api'
export type { DictTypeVO } from './dict/api'
