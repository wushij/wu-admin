/** 子域领域类型（从上帝类型文件拆解） */

export interface RoleVO {
  id: number
  name: string
  code: string
  status?: number
  sort?: number
  remark?: string
  dataScope?: number
  /** 自定义数据范围的部门 ID，逗号分隔 */
  dataScopeDeptIds?: string
  createTime?: string
}

export interface RoleSaveDTO {
  id?: number | null
  name: string
  code: string
  sort?: number
  status?: number
  remark?: string
  /** 数据范围 1:全部 2:自定义 3:本部门 4:本部门及以下 5:仅本人 */
  dataScope?: number
  /** 自定义数据范围部门 ID，逗号分隔 */
  dataScopeDeptIds?: string
}
