import { reactive } from 'vue'

export interface LightboxOptions {
  urls: string[]
  current?: string | number
}

interface LightboxState {
  visible: boolean
  urls: string[]
  index: number
}

export const lightboxState = reactive<LightboxState>({
  visible: false,
  urls: [],
  index: 0,
})

export function openLightbox(options: LightboxOptions) {
  const urls = options.urls.filter(Boolean)
  if (!urls.length) return

  let idx = 0
  if (typeof options.current === 'number') {
    idx = Math.min(Math.max(options.current, 0), urls.length - 1)
  } else if (typeof options.current === 'string') {
    const found = urls.indexOf(options.current)
    idx = found >= 0 ? found : 0
  }

  // #ifdef H5
  lightboxState.urls = urls
  lightboxState.index = idx
  lightboxState.visible = true
  // #endif

  // #ifndef H5
  uni.previewImage({
    urls,
    current: urls[idx],
  })
  // #endif
}

export function closeLightbox() {
  lightboxState.visible = false
}

export function setLightboxIndex(index: number) {
  if (!lightboxState.urls.length) return
  lightboxState.index = Math.min(Math.max(index, 0), lightboxState.urls.length - 1)
}
