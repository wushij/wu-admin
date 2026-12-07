/** 子域领域类型（从上帝类型文件拆解） */

export interface DictTypeVO {
  id: number
  dictName: string
  dictType: string
  status?: number
  remark?: string
  dataCount?: number
  createTime?: string
}

export interface DictTypeSaveDTO {
  id?: number
  dictName: string
  dictType: string
  status?: number
  remark?: string
}

export interface DictDataItem {
  id?: number
  dictType?: string
  dictLabel: string
  dictValue: string
  listClass?: string
  status?: number
  sort?: number
  isDefault?: number
  remark?: string
}

export interface DictOption {
  label: string
  value: string | number
  raw?: DictDataItem
}
