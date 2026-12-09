import { ref, reactive, onMounted, nextTick } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, type FormInstance } from 'element-plus'
import type { ElTree } from 'element-plus'
import {
  getUserPage,
  createUser,
  updateUser,
  deleteUser,
  restoreUser,
  assignUserRole,
  updateUserStatus,
  resetUserPassword,
  unlockUserLogin,
  getUserRoleIds,
  type UserVO,
  type UserSaveDTO,
  type UserPageQuery,
} from '@/platform/iam/user/api'
import { getRoleList, type RoleVO } from '@/platform/iam/role/api'
import { getDeptTree, type DeptVO } from '@/platform/iam/org/api/dept'
import { displayOrgTree } from '@/shared/utils/tree/org-tree'
import { buildUnlockLoginConfirm } from '@/shared/security/login-lock'
import { getPostList, type PostVO } from '@/platform/iam/org/api/post'
import { encryptPasswordForTransport } from '@/shared/security/password-crypto'
import { toastLocalError } from '@/shared/http/axiosError'
import { openAlertDialog } from '@/shared/ui/feedback/useAlertDialog'
import { showSnackbar } from '@/shared/ui/feedback/useSnackbar'

export function useUserPage() {
  const route = useRoute()
  const loading = ref(false)
  const total = ref(0)
  const userList = ref<UserVO[]>([])
  const dialogVisible = ref(false)
  const dialogTitle = ref('')
  const roleDialogVisible = ref(false)
  const resetPwdVisible = ref(false)
  const formRef = ref<FormInstance | null>(null)
  const deptTreeRef = ref<InstanceType<typeof ElTree> | null>(null)
  const currentUser = ref<Partial<UserVO>>({})
  const selectedRole = ref<number | undefined>(undefined)
  const roleOptions = ref<RoleVO[]>([])
  const deptOptions = ref<DeptVO[]>([])
  const deptSelectOptions = ref<DeptVO[]>([])
  const postOptions = ref<PostVO[]>([])

  const queryParams = reactive<UserPageQuery>({
    pageNo: 1,
    pageSize: 10,
    username: '',
    mobile: '',
    status: null,
    deptId: null,
    loginLocked: undefined,
  })

  /** 状态筛选：启用 / 禁用 / 锁定（锁定走 loginLocked，非 status 字段） */
  const statusFilter = ref<'' | '1' | '0' | 'locked'>('')

  function applyStatusFilter() {
    if (statusFilter.value === 'locked') {
      queryParams.status = null
      queryParams.loginLocked = true
      return
    }
    queryParams.loginLocked = undefined
    if (statusFilter.value === '1') {
      queryParams.status = 1
    } else if (statusFilter.value === '0') {
      queryParams.status = 0
    } else {
      queryParams.status = null
    }
  }

  const form = reactive<UserSaveDTO>({
    id: null,
    username: '',
    nickname: '',
    password: '',
    mobile: '',
    email: '',
    deptId: null,
    status: 1,
    roleId: undefined,
    postIds: [],
    remark: '',
  })

  const resetPwdForm = reactive<{ id: number | null; username: string; password: string }>({
    id: null,
    username: '',
    password: '',
  })

  const rules = {
    username: [
      { required: true, message: '请输入用户名', trigger: 'blur' },
      {
        pattern: /^[a-zA-Z0-9_]{4,12}$/,
        message: '用户名只能包含字母、数字、下划线，长度4-12位',
        trigger: 'blur',
      },
    ],
    nickname: [{ required: true, message: '请输入昵称', trigger: 'blur' }],
    password: [
      { required: true, message: '请输入密码', trigger: 'blur' },
      { min: 6, max: 50, message: '密码长度 6~50 个字符', trigger: 'blur' },
    ],
    roleId: [{ required: true, message: '请选择角色', trigger: 'change' }],
  }

  const getList = async () => {
    loading.value = true
    try {
      applyStatusFilter()
      const res = await getUserPage(queryParams)
      userList.value = res.data.list || []
      total.value = res.data.total || 0
    } catch (error) {
      console.error(error)
    } finally {
      loading.value = false
    }
  }

  const handleDeptClick = (data: DeptVO | null) => {
    queryParams.deptId = data?.id ?? null
    queryParams.pageNo = 1
    getList()
  }

  const handleQuery = () => {
    queryParams.pageNo = 1
    getList()
  }

  const resetQuery = () => {
    queryParams.username = ''
    queryParams.mobile = ''
    statusFilter.value = ''
    queryParams.status = null
    queryParams.loginLocked = undefined
    handleQuery()
  }

  const handleStatusChange = async (row: UserVO) => {
    if (row.status !== 0 && row.status !== 1) return
    const nextStatus = row.status
    const prevStatus = nextStatus === 1 ? 0 : 1
    const text = nextStatus === 1 ? '启用' : '禁用'
    if (nextStatus === 0) {
      const ok = await openAlertDialog({
        title: `禁用用户账号`,
        targetName: row.username,
        message: '禁用后该用户将无法继续登录控制台并立即失效。',
        severity: 'warning',
        confirmText: '确认禁用',
        onConfirm: async () => {
          if (row.id == null) return
          await updateUserStatus(row.id, nextStatus)
        },
      })
      if (!ok) {
        row.status = prevStatus
        return
      }
      ElMessage.success(`${text}成功`)
      return
    }
    try {
      if (row.id == null) return
      await updateUserStatus(row.id, nextStatus)
      showSnackbar({
        message: `已启用用户「${row.username}」`,
        variant: 'success',
        actionLabel: '撤销',
        onAction: async () => {
          await updateUserStatus(row.id, prevStatus)
          row.status = prevStatus
        },
      })
    } catch {
      row.status = prevStatus
    }
  }

  const handleCommand = (command: string, row: UserVO) => {
    switch (command) {
      case 'resetPwd':
        handleResetPwd(row)
        break
      case 'assignRole':
        handleAssignRole(row)
        break
      case 'unlockLogin':
        handleUnlockLogin(row)
        break
      case 'delete':
        handleDelete(row)
        break
    }
  }

  const handleResetPwd = (row: UserVO) => {
    resetPwdForm.id = row.id
    resetPwdForm.username = row.username
    resetPwdForm.password = ''
    resetPwdVisible.value = true
  }

  const handleUnlockLogin = async (row: UserVO) => {
    const { title, content } = buildUnlockLoginConfirm(row)
    await openAlertDialog({
      title,
      targetName: row.username,
      message: content,
      severity: 'warning',
      confirmText: '解除锁定',
      onConfirm: async () => {
        await unlockUserLogin(row.id)
        ElMessage.success('已解除登录锁定')
        getList()
      },
    })
  }

  const submitResetPwd = async () => {
    if (!resetPwdForm.password) {
      ElMessage.warning('请输入新密码')
      return
    }
    if (resetPwdForm.password.length < 6 || resetPwdForm.password.length > 50) {
      ElMessage.warning('密码长度 6~50 个字符')
      return
    }
    if (resetPwdForm.id == null) return
    try {
      await resetUserPassword(resetPwdForm.id, encryptPasswordForTransport(resetPwdForm.password))
      ElMessage.success('重置密码成功')
      resetPwdVisible.value = false
    } catch (error) {
      // 网络错误已由拦截器统一提示；本地错误（如口令加密失败）在这里补提示
      toastLocalError(error)
    }
  }

  const ensureRoleOptions = async () => {
    if (roleOptions.value.length === 0) {
      const res = await getRoleList()
      roleOptions.value = res.data || []
    }
  }

  const handleAdd = async () => {
    resetForm()
    dialogTitle.value = '新增用户'
    await ensureRoleOptions()
    const defaultRole = roleOptions.value.find((r) => r.code === 'user') || roleOptions.value[0]
    if (defaultRole) {
      form.roleId = defaultRole.id
    }
    dialogVisible.value = true
  }

  const handleEdit = async (row: UserVO) => {
    resetForm()
    dialogTitle.value = '编辑用户'
    Object.assign(form, row)
    await ensureRoleOptions()
    if (row.roleIds && row.roleIds.length > 0) {
      form.roleId = [...row.roleIds][0]
    }
    form.postIds = row.postIds ? [...row.postIds] : []
    dialogVisible.value = true
  }

  /** 列表软删除进回收站：直接执行并提供 Snackbar 撤销恢复 */
  const handleDelete = async (row: UserVO) => {
    await deleteUser(row.id)
    getList()
    showSnackbar({
      message: `已将用户「${row.username}」移至回收站`,
      variant: 'info',
      actionLabel: '撤销',
      onAction: async () => {
        await restoreUser(row.id)
        ElMessage.success(`已恢复用户「${row.username}」`)
        getList()
      },
    })
  }

  const handleAssignRole = async (row: UserVO) => {
    currentUser.value = row
    const res = await getUserRoleIds(row.id)
    const roleIds = res.data || []
    selectedRole.value = roleIds.length > 0 ? roleIds[0] : undefined
    await ensureRoleOptions()
    roleDialogVisible.value = true
  }

  const submitAssignRole = async () => {
    const userId = currentUser.value.id
    if (userId == null) return
    const roleIds = selectedRole.value != null ? [selectedRole.value] : []
    await assignUserRole({ userId, roleIds })
    ElMessage.success('分配成功')
    roleDialogVisible.value = false
    getList()
  }

  const resetForm = () => {
    form.id = null
    form.username = ''
    form.nickname = ''
    form.password = ''
    form.mobile = ''
    form.email = ''
    form.deptId = null
    form.status = 1
    form.roleId = undefined
    form.postIds = []
    form.remark = ''
  }

  const submitForm = async () => {
    if (!formRef.value) return
    try {
      await formRef.value.validate()
    } catch {
      return
    }
    try {
      if (form.id) {
        await updateUser(form)
        ElMessage.success('修改成功')
      } else {
        await createUser({
          ...form,
          // 口令加密可能失败：必须在这里中止，不能把明文或空口令提交上去
          password: form.password ? encryptPasswordForTransport(form.password) : form.password,
        })
        ElMessage.success('新增成功')
      }
      dialogVisible.value = false
      getList()
    } catch (error) {
      // 网络错误已由拦截器统一提示；本地错误（如口令加密失败）在这里补提示
      toastLocalError(error)
    }
  }

  const loadDeptTree = async () => {
    const res = await getDeptTree()
    deptOptions.value = displayOrgTree(res.data || [])
    deptSelectOptions.value = res.data || []
  }

  const loadPostOptions = async () => {
    const res = await getPostList()
    postOptions.value = res.data || []
  }

  onMounted(async () => {
    await loadDeptTree()
    loadPostOptions()
    const deptIdFromRoute = route.query.deptId
    if (deptIdFromRoute) {
      const deptId = Number(deptIdFromRoute)
      if (!Number.isNaN(deptId) && deptId > 0) {
        queryParams.deptId = deptId
        await nextTick()
        deptTreeRef.value?.setCurrentKey(deptId)
      }
    }
    const statusFromRoute = route.query.status
    if (statusFromRoute !== undefined && statusFromRoute !== '') {
      const status = Number(statusFromRoute)
      if (!Number.isNaN(status)) {
        statusFilter.value = status === 1 ? '1' : status === 0 ? '0' : ''
      }
    }
    getList()
  })

  return {
    loading,
    total,
    userList,
    dialogVisible,
    dialogTitle,
    roleDialogVisible,
    resetPwdVisible,
    formRef,
    deptTreeRef,
    currentUser,
    selectedRole,
    roleOptions,
    deptOptions,
    deptSelectOptions,
    postOptions,
    queryParams,
    statusFilter,
    form,
    resetPwdForm,
    rules,
    getList,
    handleDeptClick,
    handleQuery,
    resetQuery,
    handleStatusChange,
    handleCommand,
    submitResetPwd,
    handleAdd,
    handleEdit,
    submitAssignRole,
    submitForm,
  }
}
