/** 工作台分组壳（仅负责分组标题与顺序，入口项由各模块 module.ts 自注册） */
export interface QuickEntryGroup {
  title: string
  keys: string[]
}

export const quickEntryGroups: QuickEntryGroup[] = [
  { title: '系统管理', keys: ['user', 'role', 'menu', 'org', 'dict', 'recycle', 'config'] },
  { title: '文件管理', keys: ['file'] },
  { title: '流程中心', keys: ['approval', 'ticket'] },
  { title: '消息协作', keys: ['chat', 'notice'] },
  { title: 'AI 管理', keys: ['ai-model', 'ai-knowledge'] },
  { title: '监控运维', keys: ['online', 'server', 'cache', 'job', 'api-access'] },
  { title: '日志审计', keys: ['security', 'oper-log', 'login-log'] },
]
