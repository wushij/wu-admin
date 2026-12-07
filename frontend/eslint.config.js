import js from '@eslint/js'
import pluginVue from 'eslint-plugin-vue'
import tseslint from 'typescript-eslint'
import globals from 'globals'

export default tseslint.config(
  { ignores: ['dist/**', 'node_modules/**'] },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  ...pluginVue.configs['flat/essential'],
  {
    files: ['**/*.{ts,vue}'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: {
        ...globals.browser,
        ...globals.es2021,
      },
      parserOptions: {
        parser: tseslint.parser,
      },
    },
    rules: {
      '@typescript-eslint/no-explicit-any': 'error',
      '@typescript-eslint/no-unused-vars': [
        'error',
        { argsIgnorePattern: '^_', varsIgnorePattern: '^_' },
      ],
      'no-empty': ['error', { allowEmptyCatch: true }],
      // 单文件体量硬线：超过 1000 行必须先按职责拆分（见 .agents/skills/senior-frontend 第 15 节）
      'max-lines': [
        'error',
        { max: 1000, skipBlankLines: true, skipComments: true },
      ],
      'vue/multi-word-component-names': 'off',
      'vue/no-v-html': 'off',
      'vue/no-deprecated-filter': 'off',
    },
  },
  {
    // Markdown 渲染引擎（第三方解析器移植代码）局部豁免：
    // 这些文件含大量正则转义与控制字符匹配，属于解析器完整性的必要组成，改写会引入渲染回归。
    files: ['src/platform/assistant/chat/markdown/**/*.ts'],
    rules: {
      'max-lines': 'off',
      'no-useless-escape': 'off',
      'no-control-regex': 'off',
    },
  },
)
