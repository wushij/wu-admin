/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_API_BASE_URL: string
  readonly VITE_API_PRODUCTION_ORIGIN?: string
  readonly VITE_APP_TITLE: string
  readonly VITE_APP_VERSION: string
  readonly VITE_APP_ENV: string
  /** 可选：地球贴图 CDN/OSS 基址（例如 https://cdn.example.com/earth） */
  readonly VITE_EARTH_TEXTURE_BASE?: string
  readonly UNI_PLATFORM: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}

declare module '*.vue' {
  import { DefineComponent } from 'vue'
  const component: DefineComponent<object, object, unknown>
  export default component
}

// uni-h5 运行时包内没有类型声明，这里只声明本项目用到的形态
declare module '@dcloudio/uni-h5' {
  const runtime: Record<string, unknown>
  export = runtime
}
