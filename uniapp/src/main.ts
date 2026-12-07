// 必须最先执行：把 H5 运行时 API 挂回全局 uni，供 luch-request 等第三方库使用
import '@/app/plugins/h5-global-uni'
// 注意：createSSRApp 必须出现在入口源码中。
// @dcloudio/uni-h5-vite 依据该标识选择 H5 注入策略，缺失会误走 Vue2 兼容分支导致白屏。
import { createSSRApp } from 'vue'
import App from './App.vue'
import { bootstrapApp } from '@/app/bootstrap'

export function createApp() {
  const app = createSSRApp(App)
  bootstrapApp(app)
  return { app }
}
