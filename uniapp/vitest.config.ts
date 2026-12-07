import { defineConfig } from 'vitest/config'
import path from 'node:path'

/**
 * 移动端单元测试配置：
 * - 不加载 @dcloudio/vite-plugin-uni（避免 UniApp 编译器介入 Node 测试环境）；
 * - 仅提供 @ -> src 别名与 uni 全局 Mock。
 */
export default defineConfig({
  resolve: {
    alias: {
      '@': path.resolve(__dirname, 'src'),
    },
  },
  test: {
    environment: 'node',
    setupFiles: ['./tests/setup.ts'],
    include: ['tests/**/*.test.ts'],
  },
})
