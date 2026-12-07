<template>
  <div class="app-container module-page user-page">
    <PageHeader
      title="用户管理"
      description="管理系统账号，支持部门筛选、角色分配与状态控制"
      :icon="MODULE_PAGE_ICON.user"
      :stats="[{ label: '用户总数', value: total }]"
    />

    <div class="user-layout">
      <aside class="user-layout__side">
        <UserDeptTree ref="deptTreeComponentRef" :dept-options="deptOptions" @dept-click="handleDeptClick" />
      </aside>
      <section class="user-layout__main">
        <UserMainPanel
          v-model:status-filter="statusFilter"
          :query-params="queryParams"
          :user-list="userList"
          :loading="loading"
          :total="total"
          @query="handleQuery"
          @reset-query="resetQuery"
          @add="handleAdd"
          @load="getList"
          @status-change="handleStatusChange"
          @edit="handleEdit"
          @command="handleCommand"
        />
      </section>
    </div>

    <UserFormDialog
      ref="formDialogRef"
      v-model:visible="dialogVisible"
      :title="dialogTitle"
      :form="form"
      :rules="rules"
      :dept-select-options="deptSelectOptions"
      :post-options="postOptions"
      :role-options="roleOptions"
      @submit="submitForm"
    />

    <UserRoleDialog
      v-model:visible="roleDialogVisible"
      v-model:selected-role="selectedRole"
      :current-user="currentUser"
      :role-options="roleOptions"
      @submit="submitAssignRole"
    />

    <UserResetPwdDialog
      v-model:visible="resetPwdVisible"
      :form="resetPwdForm"
      @submit="submitResetPwd"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, watchEffect, defineAsyncComponent } from 'vue'
import PageHeader from '@/shared/ui/primitives/PageHeader.vue'
import { MODULE_PAGE_ICON } from '@/shared/ui/icons/module-page-icons'
import UserDeptTree from './UserDeptTree.vue'
import UserMainPanel from './UserMainPanel.vue'
import { useUserPage } from '../composables/useUserPage'

const UserFormDialog = defineAsyncComponent(() => import('./UserFormDialog.vue'))
const UserRoleDialog = defineAsyncComponent(() => import('./UserRoleDialog.vue'))
const UserResetPwdDialog = defineAsyncComponent(() => import('./UserResetPwdDialog.vue'))

const deptTreeComponentRef = ref<InstanceType<typeof UserDeptTree> | null>(null)
const formDialogRef = ref<InstanceType<typeof UserFormDialog> | null>(null)

const {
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
} = useUserPage()

watchEffect(() => {
  deptTreeRef.value = deptTreeComponentRef.value?.treeRef ?? null
  formRef.value = formDialogRef.value?.formRef ?? null
})
</script>

<style scoped lang="scss">
.user-page {
  padding: 0;
  display: flex;
  flex-direction: column;
  min-height: 100%;
}

.user-layout {
  display: flex;
  gap: var(--space-4);
  align-items: stretch;
  flex: 1 0 auto;
}

.user-layout__side {
  width: 280px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
}

.user-layout__main {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

@media (max-width: 960px) {
  .user-layout {
    flex-direction: column;
  }
  .user-layout__side {
    width: 100%;
  }
}
</style>
