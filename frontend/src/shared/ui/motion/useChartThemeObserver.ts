import { onMounted, onUnmounted } from 'vue'

/**
 * 监听全局明暗模式与主题皮肤切换，自动触发图表重绘并在组件卸载时注销。
 *
 * <p>带生命周期的响应式逻辑，按分层约定放在 {@code composables/}，
 * 与 {@code utils/chartTheme.ts} 的纯计算函数分开。</p>
 */
export function useChartThemeObserver(onThemeChange: () => void | Promise<void>) {
  let observer: MutationObserver | null = null

  onMounted(() => {
    observer = new MutationObserver(() => {
      void onThemeChange()
    })
    observer.observe(document.documentElement, {
      attributes: true,
      attributeFilter: ['class', 'style'],
    })
  })

  onUnmounted(() => {
    observer?.disconnect()
    observer = null
  })
}
