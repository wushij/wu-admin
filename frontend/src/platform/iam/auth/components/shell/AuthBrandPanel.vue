<template>
  <aside class="auth-brand">
    <div class="auth-brand__inner">
      <div class="auth-brand__visual">
        <div class="auth-brand__earth3d" role="img" :aria-label="`3D 地球 · ${title}`">
          <!--
            地球是纯装饰视觉，不能阻塞登录表单与验证码渲染。
            这里用异步组件把它从首屏主包里拆出去：登录框立刻出现，
            three.js 在后台下载完成后再淡入。加载失败也不影响登录。
          -->
          <Suspense>
            <Earth3DAsync v-if="earthVisible" transparent :show-stars="false" />
            <template #fallback>
              <div class="earth-placeholder" aria-hidden="true"></div>
            </template>
          </Suspense>
        </div>
      </div>
      <h1 class="auth-brand__title">{{ title }}</h1>
      <p class="auth-brand__tagline">{{ tagline }}</p>
    </div>
  </aside>
</template>

<script setup lang="ts">
import { defineAsyncComponent, onBeforeUnmount, onMounted, ref } from 'vue'

defineProps<{
  title: string
  tagline: string
}>()

/**
 * 异步加载地球组件。
 *
 * <p>three.js 及其后处理模块体积较大，在弱网或小带宽服务器上会占用数秒。
 * 登录页的核心任务是「让用户尽快看到并操作表单」，因此把地球降级为
 * 非阻塞的可选视觉，单独拆包并延迟挂载。</p>
 */
const Earth3DAsync = defineAsyncComponent({
  loader: () => import('@/platform/iam/auth/components/earth/Earth3D.vue'),
  // 加载失败时不弹错，静默保留占位（地球只是装饰，缺了不影响登录）
  onError: (_error, _retry, fail) => fail(),
})

const earthVisible = ref(false)
let mountTimer: ReturnType<typeof setTimeout> | undefined

onMounted(() => {
  // 延后到首屏关键内容绘制之后再挂载，避免与登录表单争抢主线程与带宽。
  // 使用 requestIdleCallback（不支持时退回 setTimeout），确保不阻塞首次渲染。
  const start = () => {
    earthVisible.value = true
  }
  const ric = (window as unknown as {
    requestIdleCallback?: (cb: () => void, opts?: { timeout: number }) => number
  }).requestIdleCallback
  if (typeof ric === 'function') {
    ric(start, { timeout: 1200 })
  } else {
    mountTimer = setTimeout(start, 600)
  }
})

onBeforeUnmount(() => {
  if (mountTimer) clearTimeout(mountTimer)
})
</script>

<style scoped>
.auth-brand {
  align-self: center;
  flex: 1 1 46%;
  min-width: 0;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: clamp(16px, 3vw, 40px) clamp(16px, 3vw, 44px);
  animation: authBrandIn 0.75s cubic-bezier(0.16, 1, 0.3, 1) both;
}

.auth-brand__inner {
  position: relative;
  z-index: 1;
  text-align: center;
  max-width: 420px;
  transform: translateY(-12px);
  display: flex;
  flex-direction: column;
  align-items: center;
}

.auth-brand__visual {
  position: relative;
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: clamp(220px, 28vw, 300px);
}

.auth-brand__earth3d {
  --earth-view-size: min(320px, 72vw);
  width: var(--earth-view-size);
  height: var(--earth-view-size);
  margin: 0 auto;
  flex-shrink: 0;
  background: transparent;
  pointer-events: auto;
}

/*
 * 地球加载占位：一个极淡的同心圆光环，尺寸与真实地球一致，
 * 保证 three.js 到位前后不发生布局跳动，也不会让用户看到空白。
 */
.earth-placeholder {
  width: 100%;
  height: 100%;
  border-radius: 50%;
  background:
    radial-gradient(circle at 50% 50%, rgba(56, 189, 248, 0.1) 0%, transparent 62%),
    radial-gradient(circle at 50% 50%, rgba(148, 163, 184, 0.05) 0%, transparent 72%);
  box-shadow:
    inset 0 0 0 1px rgba(125, 211, 252, 0.12),
    0 0 60px rgba(56, 189, 248, 0.08);
}

.auth-brand__title {
  margin: -4px 0 6px;
  font-size: clamp(1.75rem, 3.6vw, 2.35rem);
  font-weight: 700;
  letter-spacing: 0.02em;
  line-height: 1.2;
  color: #f8fafc;
}

.auth-brand__tagline {
  margin: 0;
  font-size: clamp(14px, 1.4vw, 16px);
  color: rgba(226, 232, 240, 0.84);
  letter-spacing: 0.1em;
  font-weight: 400;
}

@keyframes authBrandIn {
  from {
    opacity: 0;
    transform: translateX(-24px);
  }
  to {
    opacity: 1;
    transform: translateX(0);
  }
}

@media (prefers-reduced-motion: reduce) {
  .auth-brand {
    animation: none !important;
  }
}

@media (max-width: 960px) {
  .auth-brand {
    position: relative;
    align-self: stretch;
    height: auto;
    flex: none;
    width: 100%;
    padding: 24px 20px 18px;
    border-bottom: 1px solid rgba(255, 255, 255, 0.1);
  }
  .auth-brand__inner {
    transform: none;
  }
  .auth-brand__visual {
    min-height: 220px;
  }
  .auth-brand__earth3d {
    --earth-view-size: min(240px, 68vw);
  }
}
</style>
