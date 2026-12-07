/** 子域领域类型（从上帝类型文件拆解） */

export interface ApprovalVO {
  id: number
  formNo?: string
  formType?: string
  title?: string
  content?: string
  status?: string
  applicantUserId?: number
  approverUserId?: number
  applicantName?: string
  approverName?: string
  resultRemark?: string
  createTime?: string
  updateTime?: string
}

export interface ApprovalRecordVO {
  id: number
  formId?: number
  operatorUserId?: number
  operatorName?: string
  action?: string
  remark?: string
  createTime?: string
}

export interface ApprovalCreateDTO {
  formType: string
  title: string
  approverUserId: number | null
  content: string
}

export interface ApprovalPageQuery {
  pageNo?: number
  pageSize?: number
  title?: string
  formType?: string
  status?: string
}
