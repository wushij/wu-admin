/** 子域领域类型（从上帝类型文件拆解） */

export interface MenuVO {
  id: number
  name: string
  permission?: string
  type?: number
  sort?: number
  parentId?: number
  path?: string
  icon?: string
  component?: string
  status?: number
  isFrame?: number
  children?: MenuVO[]
}

export interface MenuSaveDTO {
  id?: number | null
  parentId?: number
  name: string
  type: number
  path?: string
  component?: string
  permission?: string
  sort?: number
  icon?: string
  status?: number
  isFrame?: number
}
