import { computed } from 'vue'
import { usePermission } from '@/shared/session/permission/usePermission'

export function useModulePermission(permission: string) {
  const { hasPerm } = usePermission()
  const allowed = computed(() => hasPerm(permission))
  return { allowed, hasPerm }
}
