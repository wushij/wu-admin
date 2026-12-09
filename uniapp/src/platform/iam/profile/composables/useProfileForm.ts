import { ref, reactive, computed, watch } from 'vue'
import { getProfile, updateProfile, uploadAvatar } from '@/shared/iam/profile/api'
import { useAppStore } from '@/shared/site/app.store'
import { fileDisplayUrl } from '@/shared/http/file-url'
import { logger } from '@/shared/utils/logger'
import { useUserStore } from '@/shared/session/user.store'

export function useProfileForm() {
  const loading = ref(false)
  const saving = ref(false)
  const uploading = ref(false)
  const smsEnabled = ref(false)
  const avatarUrl = ref('')
  const form = reactive({
    userId: undefined as number | undefined,
    nickname: '',
    email: '',
    username: '',
    deptName: '',
    mobile: '',
    updateTime: '',
    roleNames: [] as string[],
    postNames: [] as string[],
  })

  const hasBoundMobile = computed(() => /^1[3-9]\d{9}$/.test((form.mobile || '').trim()))
  const hasBoundEmail = computed(() => /^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$/.test((form.email || '').trim()))

  function maskMobile(mobile?: string) {
    const m = (mobile || '').trim()
    if (!/^1[3-9]\d{9}$/.test(m)) return m || '未绑定手机号'
    return `${m.slice(0, 3)} **** ${m.slice(-4)}`
  }

  function maskEmail(email?: string) {
    const e = (email || '').trim()
    if (!e) return '未绑定'
    const [name, domain] = e.split('@')
    if (!domain) return e
    if (name.length <= 2) return `${name.slice(0, 1)}****@${domain}`
    return `${name.slice(0, 2)}****@${domain}`
  }

  async function load() {
    const isFirstLoad = !form.username
    if (isFirstLoad) {
      loading.value = true
    }
    try {
      // 复用 app store 的公开配置，避免个人中心重复请求 /auth/config
      const appStore = useAppStore()
      const [, profileRes] = await Promise.all([appStore.ensurePublicConfigLoaded(), getProfile()])
      smsEnabled.value = appStore.publicConfig?.login?.smsEnabled === true
      const data = profileRes.data
      form.userId = data.userId
      if (isFirstLoad) {
        form.nickname = data.nickname || ''
      }
      form.email = data.email || ''
      form.username = data.username || ''
      form.deptName = data.deptName || ''
      form.mobile = data.mobile || ''
      form.updateTime = data.updateTime || ''
      form.roleNames = data.roleNames || []
      form.postNames = data.postNames || []
      avatarUrl.value = data.avatar ? fileDisplayUrl(data.avatar) : ''
    } catch (e) {
      logger.error(e)
      if (isFirstLoad) {
        uni.showToast({ title: '加载资料失败', icon: 'none' })
      }
    } finally {
      if (isFirstLoad) {
        loading.value = false
      }
    }
  }

  async function syncUserStore() {
    try {
      await useUserStore().getUserInfo()
    } catch (e) {
      logger.warn('同步用户信息失败', e)
    }
  }

  async function pickAvatar() {
    let filePath: string | undefined
    try {
      const choose = await uni.chooseImage({ count: 1, sizeType: ['compressed'] })
      filePath = choose.tempFilePaths?.[0]
    } catch (e) {
      const errMsg = (e as { errMsg?: string })?.errMsg || ''
      if (/cancel|取消/i.test(errMsg)) return
      logger.error(e)
      uni.showToast({ title: '选择图片失败', icon: 'none' })
      return
    }
    if (!filePath) return

    uploading.value = true
    try {
      const res = await uploadAvatar(filePath)
      const url = res.data?.url
      if (!url) {
        uni.showToast({ title: '上传失败', icon: 'none' })
        return
      }
      await updateProfile({ avatar: url })
      avatarUrl.value = fileDisplayUrl(url)
      useUserStore().patchUserInfo({ avatar: url })
      await syncUserStore()
      uni.showToast({ title: '头像已更新', icon: 'success' })
    } catch (e) {
      logger.error(e)
      uni.showToast({ title: '头像上传失败', icon: 'none' })
    } finally {
      uploading.value = false
    }
  }

  const fieldErrors = reactive({
    nickname: '',
  })

  watch(() => form.nickname, () => {
    if (fieldErrors.nickname) fieldErrors.nickname = ''
  })

  async function save() {
    if (!form.nickname.trim()) {
      fieldErrors.nickname = '请输入昵称'
      return
    }
    fieldErrors.nickname = ''
    saving.value = true
    try {
      await updateProfile({
        nickname: form.nickname.trim(),
        email: form.email.trim() || undefined,
      })
      useUserStore().patchUserInfo({ nickname: form.nickname.trim() })
      await syncUserStore()
      uni.showToast({ title: '保存成功', icon: 'success' })
    } catch (e) {
      logger.error(e)
    } finally {
      saving.value = false
    }
  }

  return {
    loading,
    saving,
    uploading,
    smsEnabled,
    avatarUrl,
    form,
    fieldErrors,
    hasBoundMobile,
    maskMobile,
    hasBoundEmail,
    maskEmail,
    load,
    pickAvatar,
    save,
  }
}
