<template>
  <div class="chat-sidebar" :style="{ width: sidebarWidth + 'px' }">
    <div class="sidebar-header">
      <el-input
        v-model="keywordModel"
        placeholder="搜索联系人、群聊"
        clearable
        size="default"
        :prefix-icon="Search"
        class="sidebar-search"
      />
    </div>
    <div class="sidebar-tabs">
      <div class="tab-segment">
        <button
          type="button"
          class="tab-segment-item"
          :class="{ active: chatMode === 'private' }"
          @click="emit('update:chatMode', 'private')"
        >
          私聊
          <span v-if="privateTabUnread" class="tab-unread-badge" />
        </button>
        <button
          type="button"
          class="tab-segment-item"
          :class="{ active: chatMode === 'group' }"
          @click="emit('update:chatMode', 'group')"
        >
          群聊
          <span v-if="groupTabUnread" class="tab-unread-badge" />
        </button>
      </div>
      <el-tooltip
        v-if="chatMode === 'group' && canCreateGroup"
        content="创建群聊（仅管理员）"
        placement="top"
        :show-after="1000"
      >
        <el-button
          circle
          size="small"
          class="tab-add-btn"
          aria-label="创建群聊（仅管理员）"
          @click="emit('create-group')"
        >
          <el-icon><Plus /></el-icon>
        </el-button>
      </el-tooltip>
    </div>
    <div v-if="chatMode === 'private'" class="contact-list">
      <div
        v-for="user in filteredUsers"
        :key="user.id"
        class="contact-item"
        :class="{ active: selectedUser?.id === user.id, blocked: user.isBlocked }"
        @click="emit('select-user', user)"
      >
        <div class="avatar-wrap">
          <el-avatar :size="40" :src="contactAvatar(user)">
            {{ avatarFallback(user.nickname || user.username) }}
          </el-avatar>
          <span v-if="onlineMap[user.id] && !user.isBlocked" class="online-dot" />
        </div>
        <div class="contact-info">
          <div class="contact-row">
            <span class="contact-name">{{ user.nickname || user.username }}</span>
            <span v-if="user.lastMessageTime" class="contact-time">{{ formatListTime(user.lastMessageTime) }}</span>
            <span v-if="user.unreadCount" class="contact-unread">{{ user.unreadCount > 99 ? '99+' : user.unreadCount }}</span>
          </div>
          <div class="contact-msg">
            <span v-if="user.isBlocked" class="blocked">已屏蔽</span>
            <span v-else>{{ user.lastMessage || '暂无消息' }}</span>
          </div>
        </div>
      </div>
      <el-empty v-if="!filteredUsers.length" description="暂无联系人" :image-size="60" />
    </div>
    <div v-else class="contact-list">
      <div
        v-for="group in filteredGroups"
        :key="group.id"
        class="contact-item"
        :class="{ active: selectedGroup?.id === group.id }"
        @click="emit('select-group', group)"
      >
        <el-avatar :size="40" :style="groupAvatarStyle(group.name)">{{ (group.name || 'G').charAt(0) }}</el-avatar>
        <div class="contact-info">
          <div class="contact-row">
            <span class="contact-name">{{ group.name }}</span>
            <span class="member-badge">{{ group.memberCount }}人</span>
            <span v-if="groupUnread(group.id)" class="contact-unread">
              {{ groupUnread(group.id) > 99 ? '99+' : groupUnread(group.id) }}
            </span>
          </div>
          <div class="contact-msg">{{ group.lastMessage || '暂无消息' }}</div>
        </div>
      </div>
      <el-empty v-if="!filteredGroups.length" description="暂无群组" :image-size="60" />
    </div>
  </div>
</template>

<script setup lang="ts">
import '../styles/chat-sidebar.css'
import { computed } from 'vue'
import { Search, Plus } from '@element-plus/icons-vue'
import type { ChatUser, ChatGroup } from '@/platform/messaging/types'

const props = defineProps<{
  searchKeyword: string
  chatMode: string
  sidebarWidth: number
  filteredUsers: ChatUser[]
  filteredGroups: ChatGroup[]
  selectedUser: ChatUser | null
  selectedGroup: ChatGroup | null
  onlineMap: Record<number, boolean>
  canCreateGroup: boolean
  privateTabUnread: number
  groupTabUnread: boolean
  contactAvatar: (user?: Pick<ChatUser, 'id' | 'avatar' | 'nickname' | 'username'> | null) => string | undefined
  formatListTime: (time?: string) => string
  groupAvatarStyle: (name?: string) => Record<string, string>
  avatarFallback: (name?: string | null) => string
  groupUnread: (groupId: number) => number
}>()

const emit = defineEmits<{
  'update:searchKeyword': [value: string]
  'update:chatMode': [value: string]
  'select-user': [user: ChatUser]
  'select-group': [group: ChatGroup]
  'create-group': []
}>()

const keywordModel = computed({
  get: () => props.searchKeyword,
  set: (value: string) => emit('update:searchKeyword', value),
})
</script>
