<template>
  <el-dialog
    :model-value="modelValue"
    title="创建群组"
    width="520px"
    destroy-on-close
    @update:model-value="(v: boolean) => emit('update:modelValue', v)"
  >
    <el-form label-width="80px">
      <el-form-item label="群名称">
        <el-input
          :model-value="newGroupName"
          maxlength="20"
          placeholder="请输入群名称"
          @update:model-value="(v: string) => emit('update:newGroupName', v)"
        />
      </el-form-item>
      <el-form-item label="群成员">
        <el-select
          :model-value="newGroupMembers"
          multiple
          filterable
          placeholder="请选择群成员"
          style="width: 100%"
          @update:model-value="(v: number[]) => emit('update:newGroupMembers', v)"
        >
          <el-option v-for="u in userOptions" :key="u.id" :label="u.nickname || u.username" :value="u.id" />
        </el-select>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" @click="emit('confirm')">确定</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import type { ChatUser } from '@/platform/messaging/types'

defineProps<{
  modelValue: boolean
  newGroupName: string
  newGroupMembers: number[]
  userOptions: ChatUser[]
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  'update:newGroupName': [value: string]
  'update:newGroupMembers': [value: number[]]
  confirm: []
}>()
</script>
