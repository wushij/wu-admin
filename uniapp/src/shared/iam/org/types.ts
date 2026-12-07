/** 子域领域类型（从上帝类型文件拆解） */

export interface DeptVO {
  id: number
  name: string
  parentId?: number
  sort?: number
  status?: number
  leaderName?: string
  leaderUserId?: number | null
  phone?: string
  email?: string
  userCount?: number
  children?: DeptVO[]
  createTime?: string
}

export interface DeptSaveDTO {
  id?: number | null
  parentId?: number | null
  name: string
  leaderName?: string
  leaderUserId?: number | null
  phone?: string
  email?: string
  sort?: number
  status?: number
}

export interface PostVO {
  id: number
  name?: string
  postName?: string
  postCode?: string
  code?: string
  parentId?: number
  sort?: number
  status?: number
  remark?: string
  children?: PostVO[]
}

export interface PostSaveDTO {
  id?: number | null
  parentId?: number | null
  postCode?: string
  postName?: string
  sort?: number
  status?: number
  remark?: string
}
