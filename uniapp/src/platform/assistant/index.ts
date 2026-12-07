/**
 * platform/assistant 公开 Facade。
 *
 * 跨模块仅允许经本文件引用（R1）；样式经 index.scss 供 App.vue 引入。
 */
export { default as AiWuAssistant } from './chat/components/shell/AiWuAssistant.vue'
export { useAiWuStore } from './chat/stores/aiWu'
