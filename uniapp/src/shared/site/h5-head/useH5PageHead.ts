import { watch } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { useAppStore } from '@/shared/site/app.store'
import { setH5DocumentTitle } from '@/shared/site/h5-head/document-head'

export function useH5PageHead(pageTitle: string) {
  const appStore = useAppStore()

  function syncHead() {
    setH5DocumentTitle(pageTitle, appStore.platformName)
  }

  onShow(syncHead)
  watch(() => appStore.platformName, syncHead)

  return { syncHead }
}
