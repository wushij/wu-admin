/**
 * shared/iam 公开出口。
 *
 * 承载主包与各业务分包共同依赖的 IAM 数据层与纯逻辑，
 * 严禁在此导出任何 UI 组件（组件属于 shared/ui 层）。
 */
export { openUserPicker, openOrgTreePicker } from './pickers'
export type { UserPickerOptions, OrgTreePickerOptions } from './pickers'

export {
  useDict,
  preloadDicts,
  getDictLabel,
  getDictOptions,
  getDictDefaultValue,
  getDictListClass,
  clearDictCache,
  reloadDictTypes,
  listClassToTagType,
} from '../dict/useDict'
export { DICT_TYPE, COMMON_DICT_TYPES } from '../dict/constants'

export { getUserList } from './user/api'
export { getRoleList } from './role/api'
export { getDeptTree } from './org/api'
export {
  setUserSelectMultiIds,
  getUserSelectMultiIds,
  clearUserSelectMultiIds,
} from './user/user-select-multi-init'
export {
  setTreeSelectPostIds,
  getTreeSelectPostIds,
  setTreeSelectDeptIds,
  getTreeSelectDeptIds,
} from './org/tree-select-init'
export {
  buildDeptNodeMaps,
  buildDeptPath,
  flattenDeptRows,
  pruneDeptSubtree,
  findDeptPathLabel,
  collectDeptAncestorIds,
  buildDeptExpandedIds,
  buildDeptExpandedIdsForMulti,
  buildDeptLabels,
  type DeptTreeRow,
} from './org/dept-tree'

export type { UserVO } from './user/types'
export type { RoleVO } from './role/types'
export type { DeptVO, PostVO } from './org/types'
export type { DictDataItem, DictOption, DictTypeVO, DictTypeSaveDTO } from '../dict/types'
export type {
  UserProfile,
  ProfileUpdateDTO,
  ChangePasswordDTO,
  ProfilePasswordSmsResetDTO,
  ProfileMobileBindSmsCodeDTO,
  ProfileMobileBindDTO,
  ProfileLoginLogQuery,
  LoginLogVO,
  ProfileLoginLogPage,
} from './profile/types'
