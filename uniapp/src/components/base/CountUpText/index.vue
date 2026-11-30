<template>
  <text class="count-up-text">{{ displayText }}</text>
</template>

<script setup lang="ts">
import { onUnmounted, ref, watch } from 'vue'

const props = withDefaults(
  defineProps<{
    value: string | number
    duration?: number
  }>(),
  {
    duration: 520,
  },
)

const displayText = ref(String(props.value ?? '0'))
let rafId: number | null = null
let currentNum = 0

function cancelRaf() {
  if (rafId !== null && typeof cancelAnimationFrame !== 'undefined') {
    cancelAnimationFrame(rafId)
    rafId = null
  }
}

function prefersReducedMotion(): boolean {
  if (typeof window === 'undefined' || !window.matchMedia) return false
  return window.matchMedia('(prefers-reduced-motion: reduce)').matches
}

function parseNumeric(raw: string | number): { num: number; decimals: number; useGrouping: boolean } | null {
  if (typeof raw === 'number' && Number.isFinite(raw)) {
    const str = String(raw)
    const dot = str.indexOf('.')
    return { num: raw, decimals: dot >= 0 ? str.length - dot - 1 : 0, useGrouping: false }
  }
  const str = String(raw ?? '').trim()
  if (!str) return null
  const normalized = str.replace(/,/g, '')
  if (!/^-?\d+(\.\d+)?$/.test(normalized)) return null
  const num = Number(normalized)
  if (!Number.isFinite(num)) return null
  const dot = normalized.indexOf('.')
  return {
    num,
    decimals: dot >= 0 ? normalized.length - dot - 1 : 0,
    useGrouping: str.includes(','),
  }
}

function formatNum(val: number, decimals: number, useGrouping: boolean): string {
  const fixed = val.toFixed(decimals)
  if (!useGrouping) return fixed
  const [intPart, decPart] = fixed.split('.')
  const grouped = intPart.replace(/\B(?=(\d{3})+(?!\d))/g, ',')
  return decPart !== undefined ? `${grouped}.${decPart}` : grouped
}

function animateTo(targetRaw: string | number) {
  cancelRaf()
  const parsed = parseNumeric(targetRaw)
  if (!parsed) {
    displayText.value = String(targetRaw ?? '—')
    return
  }

  const { num: target, decimals, useGrouping } = parsed
  if (
    prefersReducedMotion() ||
    typeof requestAnimationFrame === 'undefined' ||
    typeof performance === 'undefined' ||
    target === currentNum
  ) {
    currentNum = target
    displayText.value = formatNum(target, decimals, useGrouping)
    return
  }

  const from = currentNum
  const startTime = performance.now()
  const duration = Math.max(180, props.duration)

  const tick = (now: number) => {
    const elapsed = now - startTime
    const progress = Math.min(1, elapsed / duration)
    // Ease Out 三次方缓出
    const eased = 1 - Math.pow(1 - progress, 3)
    const val = from + (target - from) * eased
    currentNum = val
    displayText.value = formatNum(val, decimals, useGrouping)

    if (progress < 1) {
      rafId = requestAnimationFrame(tick)
    } else {
      currentNum = target
      displayText.value = formatNum(target, decimals, useGrouping)
      rafId = null
    }
  }

  rafId = requestAnimationFrame(tick)
}

watch(
  () => props.value,
  (val) => {
    animateTo(val)
  },
  { immediate: true },
)

onUnmounted(cancelRaf)
</script>

<style lang="scss" scoped>
.count-up-text {
  font-variant-numeric: tabular-nums;
}
</style>
