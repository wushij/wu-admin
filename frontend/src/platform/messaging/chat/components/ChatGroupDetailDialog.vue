<template>
  <el-dialog
    :model-value="modelValue"
    title="群组详情"
    width="600px"
    destroy-on-close
    @update:model-value="(v: boolean) => emit('update:modelValue', v)"
    @closed="emit('closed')"
  >
    <div v-if="selectedGroup" class="group-detail">
      <el-tabs
        :model-value="groupTab"
        @update:model-value="(v: string | number) => emit('update:groupTab', String(v))"
        @tab-change="(name: string | number) => emit('tab-change', name)"
      >
        <el-tab-pane label="基本信息" name="info">
          <el-form label-width="96px" class="group-form">
            <el-form-item label="群名称">
              <el-input
                :model-value="editGroupName"
                :disabled="!canEditGroup"
                placeholder="请输入群名称"
                @update:model-value="(v: string) => emit('update:editGroupName', v)"
              />
            </el-form-item>
            <el-form-item label="群公告">
              <el-input
                v-if="canEditGroup"
                :model-value="editGroupAnnouncement"
                type="textarea"
                :autosize="{ minRows: 3 }"
                resize="none"
                placeholder="请输入群公告"
                @update:model-value="(v: string) => emit('update:editGroupAnnouncement', v)"
              />
              <div v-else class="group-announcement-readonly">
                {{ editGroupAnnouncement || '暂无公告' }}
              </div>
            </el-form-item>
            <el-form-item label="消息免打扰" class="group-notify-item">
              <el-switch
                :model-value="groupNotifyMuted"
                @change="(v: string | number | boolean) => emit('notify-muted-change', v)"
              />
            </el-form-item>
          </el-form>
        </el-tab-pane>
        <el-tab-pane label="成员管理" name="members">
          <div v-if="canEditGroup" class="member-toolbar">
            <el-select
              :model-value="addMemberIds"
              multiple
              filterable
              fit-input-width
              collapse-tags
              collapse-tags-tooltip
              placeholder="选择要添加的用户"
              class="member-select"
              popper-class="member-select-popper"
              @update:model-value="(v: number[]) => emit('update:addMemberIds', v)"
            >
              <el-option v-for="u in availableAddUsers" :key="u.id" :label="u.nickname || u.username" :value="u.id" />
            </el-select>
            <el-button
              type="primary"
              size="small"
              class="member-add-btn"
              :disabled="!addMemberIds.length"
              @click="emit('add-members')"
            >
              添加成员
            </el-button>
          </div>
          <div class="member-list" v-loading="membersLoading">
            <div v-for="m in groupMembers" :key="m.id" class="member-row">
              <div class="member-row-left">
                <span class="member-name">{{ groupMemberDisplayName(m) }}</span>
                <el-tag v-if="m.role === 2" size="small" type="warning">群主</el-tag>
                <el-tag v-else-if="m.role === 1" size="small" type="info">管理员</el-tag>
                <el-tag v-if="m.muted" size="small" type="danger">禁言</el-tag>
              </div>
              <el-dropdown
                v-if="canManageMember(m)"
                trigger="click"
                @command="(cmd: string) => emit('member-action', cmd, m)"
              >
                <el-button size="small">操作</el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item v-if="isGroupOwner && m.role === 0" command="setAdmin">设为管理员</el-dropdown-item>
                    <el-dropdown-item v-if="isGroupOwner && m.role === 1" command="removeAdmin">取消管理员</el-dropdown-item>
                    <el-dropdown-item v-if="!m.muted" command="mute">禁言</el-dropdown-item>
                    <el-dropdown-item v-else command="unmute">解除禁言</el-dropdown-item>
                    <el-dropdown-item v-if="isGroupOwner && m.role !== 2" command="transfer">转让群主</el-dropdown-item>
                    <el-dropdown-item command="remove" divided>移除成员</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
            <el-empty v-if="!groupMembers.length && !membersLoading" description="暂无成员" :image-size="48" />
          </div>
        </el-tab-pane>
        <el-tab-pane label="群聊日志" name="logs">
          <div class="group-log-panel" v-loading="logsLoading">
            <el-timeline v-if="groupLogs.length">
              <el-timeline-item
                v-for="log in groupLogs"
                :key="log.id"
                :timestamp="formatTime(log.createTime)"
                placement="top"
              >
                <div class="log-content">{{ log.content }}</div>
              </el-timeline-item>
            </el-timeline>
            <el-empty v-else description="暂无群聊日志" :image-size="60" />
          </div>
        </el-tab-pane>
      </el-tabs>
      <el-divider />
      <div class="group-btns">
        <el-button v-if="canEditGroup" type="primary" size="small" @click="emit('save')">保存修改</el-button>
        <el-button v-if="isGroupOwner" type="danger" size="small" @click="emit('dissolve')">解散群组</el-button>
        <el-button v-else type="warning" size="small" @click="emit('quit')">退出群组</el-button>
      </div>
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import '../styles/chat-dialogs.css'
import { groupMemberDisplayName } from '@/platform/messaging/chat/utils/chat-message'
import { formatTime } from '@/platform/messaging/chat/composables/useChatRender'
import type { ChatUser, ChatGroup, GroupMember, ChatGroupLogItem } from '@/platform/messaging/types'

defineProps<{
  modelValue: boolean
  selectedGroup: ChatGroup | null
  groupTab: string
  groupMembers: GroupMember[]
  groupLogs: ChatGroupLogItem[]
  membersLoading: boolean
  logsLoading: boolean
  editGroupName: string
  editGroupAnnouncement: string
  addMemberIds: number[]
  groupNotifyMuted: boolean
  canEditGroup: boolean
  isGroupOwner: boolean
  availableAddUsers: ChatUser[]
  canManageMember: (member: GroupMember) => boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  'update:groupTab': [value: string]
  'update:editGroupName': [value: string]
  'update:editGroupAnnouncement': [value: string]
  'update:addMemberIds': [value: number[]]
  'tab-change': [name: string | number]
  'notify-muted-change': [value: string | number | boolean]
  'add-members': []
  'member-action': [cmd: string, member: GroupMember]
  save: []
  dissolve: []
  quit: []
  closed: []
}>()
</script>
