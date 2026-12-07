<template>
  <div class="chat-page">
    <div class="chat-shell" :class="{ 'is-fullscreen': isFullscreen }">
      <div class="chat-wrapper">
        <ChatSidebar
          v-model:search-keyword="searchKeyword"
          v-model:chat-mode="chatMode"
          :sidebar-width="sidebarWidth"
          :filtered-users="filteredUsers"
          :filtered-groups="filteredGroups"
          :selected-user="selectedUser"
          :selected-group="selectedGroup"
          :online-map="onlineMap"
          :can-create-group="canCreateGroup"
          :private-tab-unread="privateTabUnread"
          :group-tab-unread="groupTabUnread"
          :contact-avatar="contactAvatar"
          :format-list-time="formatListTime"
          :group-avatar-style="groupAvatarStyle"
          :avatar-fallback="avatarFallback"
          :group-unread="(id: number) => messageStore.getGroupUnread(id)"
          @select-user="selectUser"
          @select-group="selectGroup"
          @create-group="showCreateGroup = true"
        />
        <div class="resize-handle" @mousedown="startResize" />
        <div class="chat-main">
          <template v-if="selectedUser && !selectedGroup">
            <div class="chat-header">
              <el-avatar :size="42" :src="contactAvatar(selectedUser)">
                {{ avatarFallback(selectedUser.nickname || selectedUser.username) }}
              </el-avatar>
              <div class="header-info">
                <div class="header-name">{{ selectedUser.nickname || selectedUser.username }}</div>
                <div class="header-status">
                  <span class="status-dot" :class="onlineMap[selectedUser.id] ? 'is-online' : 'is-offline'" />
                  <span v-if="typingFromUserId === selectedUser.id">对方正在输入…</span>
                  <span v-else>{{ onlineMap[selectedUser.id] ? '在线' : '离线' }}</span>
                </div>
              </div>
              <div class="header-actions">
                <el-popover placement="bottom-end" :width="300" trigger="click">
                  <template #reference>
                    <span class="header-action-ref">
                      <el-tooltip content="搜索消息" placement="bottom" :show-after="1000">
                        <el-button link aria-label="搜索消息"><el-icon><Search /></el-icon></el-button>
                      </el-tooltip>
                    </span>
                  </template>
                  <div class="search-message-panel">
                    <el-input v-model="messageSearchKeyword" placeholder="输入关键词搜索消息" clearable size="small" :prefix-icon="Search" />
                    <div v-if="messageSearchKeyword.trim()" class="search-results">
                      <div v-for="msg in searchMessageResults" :key="msg.id" class="search-result-item" @click="scrollToMessage(msg.id)">
                        <span class="result-content">{{ formatSearchPreview(msg.content, msg.msgType) }}</span>
                        <span class="result-time">{{ formatTime(msg.sendTime) }}</span>
                      </div>
                      <el-empty v-if="!searchMessageResults.length" description="未找到相关消息" :image-size="48" />
                    </div>
                  </div>
                </el-popover>
                <el-dropdown trigger="click" @command="handlePrivateAction">
                  <el-button link><el-icon><MoreFilled /></el-icon></el-button>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item command="clear">清空聊天记录</el-dropdown-item>
                      <el-dropdown-item v-if="selectedUser.isBlocked" command="unblock">解除屏蔽</el-dropdown-item>
                      <el-dropdown-item v-else command="block" divided>屏蔽用户</el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
                <el-button link @click="isFullscreen = !isFullscreen"><el-icon><FullScreen /></el-icon></el-button>
              </div>
            </div>
            <div
              ref="messageListRef"
              class="message-list"
              v-loading="loadingHistory && !loadingMore"
              @scroll="onPrivateListScroll"
            >
              <div v-if="loadingMore" class="load-more-hint">加载中…</div>
              <div v-else-if="privateHasMore && messages.length" class="load-more-hint load-more-btn" @click="loadMorePrivate">
                查看更多历史消息
              </div>
              <template v-for="item in privateChatItems" :key="item.id">
                <div v-if="item.kind === 'time'" class="msg-time-divider">
                  <span>{{ item.text }}</span>
                </div>
                <div v-else-if="item.kind === 'recall'" class="system-msg">{{ item.text }}</div>
                <div
                  v-else-if="item.kind === 'message'"
                  :data-msg-id="item.message.id"
                  class="message-item"
                  :class="{ self: item.message.senderId === currentUserId }"
                  @contextmenu.prevent="openMessageMenu($event, item.message, 'private')"
                >
                  <div class="message-avatar">
                    <el-avatar :size="40" :src="messageAvatar(item.message)">
                      {{ avatarFallback(item.message.senderName) }}
                    </el-avatar>
                  </div>
                  <div class="message-body">
                    <div
                      v-if="item.message.msgType === CHAT_MSG_TYPE.IMAGE"
                      class="msg-image"
                      @click="openImagePreview(item.message.content)"
                    >
                      <img :src="item.message.content" alt="图片" />
                    </div>
                    <div
                      v-else-if="item.message.msgType === CHAT_MSG_TYPE.FILE"
                      class="msg-file"
                      @click="openChatFile(item.message.content)"
                    >
                      <FileTypeIcon :file-name="fileDisplayName(item.message.content)" size="sm" class="msg-file-icon" />
                      <span class="msg-file-name">{{ fileDisplayName(item.message.content) }}</span>
                    </div>
                    <div v-else class="msg-bubble" v-html="renderTextContent(item.message.content)" />
                  </div>
                </div>
              </template>
              <div v-if="!messages.length && !loadingHistory" class="message-list-empty">
                <p>暂无消息，发一句打个招呼吧</p>
              </div>
            </div>
            <div class="chat-input">
              <div class="chat-input-panel">
                <div class="chat-input-row">
                  <el-input
                    v-model="inputContent"
                    type="textarea"
                    :autosize="{ minRows: 1, maxRows: 5 }"
                    resize="none"
                    placeholder="输入消息…"
                    class="chat-textarea"
                    @keydown.enter.exact.prevent="handleSend"
                    @input="onPrivateInput"
                  />
                  <el-tooltip content="发送" placement="top" :show-after="1000">
                    <el-button
                      type="primary"
                      circle
                      class="send-btn"
                      :disabled="!inputContent.trim() || selectedUser.isBlocked"
                      aria-label="发送"
                      @click="handleSend"
                    >
                      <el-icon :size="15"><Promotion /></el-icon>
                    </el-button>
                  </el-tooltip>
                </div>
                <div class="input-toolbar">
                  <EmojiPicker @pick="(e) => (inputContent += e)" />
                  <el-upload :show-file-list="false" accept="image/*" :http-request="handleUploadImage">
                    <el-tooltip content="发送图片" placement="top" :show-after="1000">
                      <el-button link class="toolbar-btn" aria-label="发送图片">
                        <ChatToolbarIcons name="image" />
                      </el-button>
                    </el-tooltip>
                  </el-upload>
                  <el-upload :show-file-list="false" :http-request="handleUploadFile">
                    <el-tooltip content="发送文件" placement="top" :show-after="1000">
                      <el-button link class="toolbar-btn" aria-label="发送文件">
                        <ChatToolbarIcons name="file" />
                      </el-button>
                    </el-tooltip>
                  </el-upload>
                  <span class="input-toolbar__hint">Enter 发送 · Shift+Enter 换行</span>
                </div>
              </div>
            </div>
          </template>
          <template v-else-if="selectedGroup">
            <div class="chat-header">
              <el-avatar :size="42" :style="groupAvatarStyle(selectedGroup.name)">{{ (selectedGroup.name || 'G').charAt(0) }}</el-avatar>
              <div class="header-info">
                <div class="header-name">{{ selectedGroup.name }}</div>
                <div class="header-status">{{ selectedGroup.memberCount }}人</div>
              </div>
              <div class="header-actions">
                <el-popover placement="bottom-end" :width="300" trigger="click">
                  <template #reference>
                    <span class="header-action-ref">
                      <el-tooltip content="搜索消息" placement="bottom" :show-after="1000">
                        <el-button link aria-label="搜索消息"><el-icon><Search /></el-icon></el-button>
                      </el-tooltip>
                    </span>
                  </template>
                  <div class="search-message-panel">
                    <el-input v-model="messageSearchKeyword" placeholder="输入关键词搜索消息" clearable size="small" :prefix-icon="Search" />
                    <div v-if="messageSearchKeyword.trim()" class="search-results">
                      <div v-for="msg in searchMessageResults" :key="msg.id" class="search-result-item" @click="scrollToMessage(msg.id)">
                        <span class="result-content">{{ formatSearchPreview(msg.content, msg.msgType) }}</span>
                        <span class="result-time">{{ formatTime(msg.sendTime) }}</span>
                      </div>
                      <el-empty v-if="!searchMessageResults.length" description="未找到相关消息" :image-size="48" />
                    </div>
                  </div>
                </el-popover>
                <el-tooltip content="群设置" placement="bottom" :show-after="1000">
                  <el-button link aria-label="群设置" @click="openGroupDetail"><el-icon><Setting /></el-icon></el-button>
                </el-tooltip>
                <el-button link @click="isFullscreen = !isFullscreen"><el-icon><FullScreen /></el-icon></el-button>
              </div>
            </div>
            <div
              v-if="showGroupAnnouncementBar"
              class="group-announcement-bar"
              role="button"
              tabindex="0"
              @click="openAnnouncementDetail"
              @keydown.enter="openAnnouncementDetail"
            >
              <span class="announcement-bar-icon-wrap" aria-hidden="true">
                <el-icon><Bell /></el-icon>
              </span>
              <div class="announcement-bar-content">
                <span class="announcement-bar-prefix">群公告</span>
                <span class="announcement-bar-text">{{ selectedGroup?.announcement }}</span>
              </div>
              <el-icon class="announcement-bar-arrow"><ArrowRight /></el-icon>
            </div>
            <div
              ref="groupListRef"
              class="message-list"
              v-loading="loadingHistory && !loadingMore"
              @scroll="onGroupListScroll"
            >
              <div v-if="loadingMore" class="load-more-hint">加载中…</div>
              <div v-else-if="groupHasMore && groupMessages.length" class="load-more-hint load-more-btn" @click="loadMoreGroup">
                查看更多历史消息
              </div>
              <template v-for="item in groupChatItems" :key="item.id">
                <div v-if="item.kind === 'time'" class="msg-time-divider">
                  <span>{{ item.text }}</span>
                </div>
                <div v-else-if="item.kind === 'system'" class="system-msg">{{ item.text }}</div>
                <div v-else-if="item.kind === 'recall'" class="system-msg">{{ item.text }}</div>
                <div
                  v-else-if="item.kind === 'message'"
                  :data-msg-id="item.message.id"
                  class="message-item"
                  :class="{ self: item.message.senderId === currentUserId }"
                  @contextmenu.prevent="openMessageMenu($event, item.message, 'group')"
                >
                  <div class="message-avatar">
                    <el-avatar :size="40" :src="messageAvatar(item.message)">
                      {{ avatarFallback(item.message.senderName) }}
                    </el-avatar>
                  </div>
                  <div class="message-body">
                    <div
                      v-if="item.message.senderId !== currentUserId"
                      class="sender-name"
                    >
                      {{ item.message.senderName }}
                    </div>
                    <div
                      v-if="item.message.msgType === CHAT_MSG_TYPE.IMAGE"
                      class="msg-image"
                      @click="openImagePreview(item.message.content)"
                    >
                      <img :src="item.message.content" alt="图片" />
                    </div>
                    <div
                      v-else-if="item.message.msgType === CHAT_MSG_TYPE.FILE"
                      class="msg-file"
                      @click="openChatFile(item.message.content)"
                    >
                      <FileTypeIcon :file-name="fileDisplayName(item.message.content)" size="sm" class="msg-file-icon" />
                      <span class="msg-file-name">{{ fileDisplayName(item.message.content) }}</span>
                    </div>
                    <div v-else class="msg-bubble" v-html="renderTextContent(item.message.content)" />
                  </div>
                </div>
              </template>
              <div v-if="!groupMessages.length && !loadingHistory" class="message-list-empty">
                <p>暂无消息，在群里说点什么吧</p>
              </div>
            </div>
            <div class="chat-input mention-wrap">
              <ul v-if="mentionVisible" class="mention-dropdown">
                <li
                  v-for="(m, idx) in mentionCandidates"
                  :key="m.userId"
                  :class="{ active: mentionIndex === idx }"
                  @mousedown.prevent="pickMention(m)"
                >
                  <el-avatar :size="28" :src="resolveChatAvatar(m.userId, userAvatarMap, m.avatar)">
                    {{ avatarFallback(groupMemberDisplayName(m)) }}
                  </el-avatar>
                  <span>{{ groupMemberDisplayName(m) }}</span>
                </li>
                <li v-if="!mentionCandidates.length" class="mention-empty">无匹配成员</li>
              </ul>
              <div class="chat-input-panel">
                <div class="chat-input-row">
                  <el-input
                    ref="groupInputRef"
                    v-model="groupInput"
                    type="textarea"
                    :autosize="{ minRows: 1, maxRows: 5 }"
                    resize="none"
                    placeholder="输入消息，@ 提醒成员…"
                    class="chat-textarea"
                    @keydown="onGroupEnterKeydown"
                    @input="onGroupInput"
                  />
                  <el-tooltip content="发送" placement="top" :show-after="1000">
                    <el-button
                      type="primary"
                      circle
                      class="send-btn"
                      :disabled="!groupInput.trim()"
                      aria-label="发送"
                      @click="handleGroupSend"
                    >
                      <el-icon :size="15"><Promotion /></el-icon>
                    </el-button>
                  </el-tooltip>
                </div>
                <div class="input-toolbar">
                  <EmojiPicker @pick="(e) => (groupInput += e)" />
                  <el-upload :show-file-list="false" accept="image/*" :http-request="handleUploadGroupImage">
                    <el-tooltip content="发送图片" placement="top" :show-after="1000">
                      <el-button link class="toolbar-btn" aria-label="发送图片">
                        <ChatToolbarIcons name="image" />
                      </el-button>
                    </el-tooltip>
                  </el-upload>
                  <el-upload :show-file-list="false" :http-request="handleUploadGroupFile">
                    <el-tooltip content="发送文件" placement="top" :show-after="1000">
                      <el-button link class="toolbar-btn" aria-label="发送文件">
                        <ChatToolbarIcons name="file" />
                      </el-button>
                    </el-tooltip>
                  </el-upload>
                  <span class="input-toolbar__hint">Enter 发送 · Shift+Enter 换行</span>
                </div>
              </div>
            </div>
          </template>
          <div v-else class="chat-empty">
            <div class="chat-empty-inner">
              <div class="chat-empty-icon" aria-hidden="true">
                <el-icon :size="48"><ChatDotRound /></el-icon>
              </div>
              <p class="chat-empty-title">企业 IM</p>
              <p class="chat-empty-desc">选择左侧联系人或群组，开始聊天</p>
            </div>
          </div>
        </div>
      </div>
    </div>
    <div
      v-if="msgMenu.visible"
      class="msg-context-menu"
      :style="{ left: msgMenu.x + 'px', top: msgMenu.y + 'px' }"
      @click.stop
    >
      <button v-if="msgMenu.canRecall" type="button" class="msg-menu-item" @click="handleRecallMessage">
        撤回
      </button>
    </div>

    <el-image-viewer
      v-if="previewVisible && previewUrl"
      :url-list="[previewUrl]"
      teleported
      @close="previewVisible = false"
    />
    <ChatCreateGroupDialog
      v-model="showCreateGroup"
      v-model:new-group-name="newGroupName"
      v-model:new-group-members="newGroupMembers"
      :user-options="userOptions"
      @confirm="handleCreateGroup"
    />
    <ChatAnnouncementDialog
      v-model="showAnnouncementDetail"
      :publisher-avatar="announcementPublisherAvatar"
      :publisher-display="announcementPublisherDisplay"
      :publish-time="announcementPublishTimeDisplay"
      :content="selectedGroup?.announcement"
      :avatar-fallback="avatarFallback"
      @done="dismissGroupAnnouncement"
    />
    <ChatGroupDetailDialog
      v-model="showGroupDetail"
      v-model:group-tab="groupTab"
      v-model:edit-group-name="editGroupName"
      v-model:edit-group-announcement="editGroupAnnouncement"
      v-model:add-member-ids="addMemberIds"
      :selected-group="selectedGroup"
      :group-members="groupMembers"
      :group-logs="groupLogs"
      :members-loading="membersLoading"
      :logs-loading="logsLoading"
      :group-notify-muted="groupNotifyMuted"
      :can-edit-group="canEditGroup"
      :is-group-owner="isGroupOwner"
      :available-add-users="availableAddUsers"
      :can-manage-member="canManageMember"
      @tab-change="handleGroupTabChange"
      @notify-muted-change="handleGroupNotifyMutedChange"
      @add-members="handleAddMembers"
      @member-action="handleMemberAction"
      @save="handleUpdateGroup"
      @dissolve="handleDissolve"
      @quit="handleQuit"
      @closed="groupLogs = []"
    />
  </div>
</template>

<script setup lang="ts">
import ChatToolbarIcons from '@/platform/messaging/chat/components/ChatToolbarIcons.vue'
import EmojiPicker from '@/platform/messaging/chat/components/EmojiPicker.vue'
import FileTypeIcon from '@/shared/ui/icons/FileTypeIcon.vue'
import ChatSidebar from './ChatSidebar.vue'
import ChatCreateGroupDialog from './ChatCreateGroupDialog.vue'
import ChatAnnouncementDialog from './ChatAnnouncementDialog.vue'
import ChatGroupDetailDialog from './ChatGroupDetailDialog.vue'
import { groupMemberDisplayName } from '@/platform/messaging/chat/utils/chat-message'
import { useChatPage } from '../composables/useChatPage'
import '../styles/chat-page.css'

const {
  messageStore,
  currentUserId,
  userAvatarMap,
  contactAvatar,
  messageAvatar,
  chatMode,
  searchKeyword,
  selectedUser,
  selectedGroup,
  messages,
  groupMessages,
  inputContent,
  groupInput,
  loadingHistory,
  onlineMap,
  sidebarWidth,
  isFullscreen,
  canCreateGroup,
  privateHasMore,
  groupHasMore,
  loadingMore,
  typingFromUserId,
  mentionVisible,
  mentionIndex,
  groupInputRef,
  mentionCandidates,
  pickMention,
  onGroupInput,
  msgMenu,
  messageSearchKeyword,
  messageListRef,
  groupListRef,
  previewVisible,
  previewUrl,
  showCreateGroup,
  newGroupName,
  newGroupMembers,
  showGroupDetail,
  groupMembers,
  groupLogs,
  groupTab,
  membersLoading,
  logsLoading,
  editGroupName,
  editGroupAnnouncement,
  addMemberIds,
  filteredUsers,
  filteredGroups,
  privateTabUnread,
  groupTabUnread,
  searchMessageResults,
  privateChatItems,
  groupChatItems,
  userOptions,
  isGroupOwner,
  canEditGroup,
  showGroupAnnouncementBar,
  showAnnouncementDetail,
  announcementPublisherDisplay,
  announcementPublisherAvatar,
  announcementPublishTimeDisplay,
  groupNotifyMuted,
  availableAddUsers,
  selectUser,
  selectGroup,
  loadMorePrivate,
  loadMoreGroup,
  onPrivateListScroll,
  onGroupListScroll,
  handleSend,
  handleGroupSend,
  handleUploadImage,
  handleUploadGroupImage,
  handleUploadFile,
  handleUploadGroupFile,
  handleCreateGroup,
  openGroupDetail,
  handleQuit,
  handleDissolve,
  handlePrivateAction,
  handleUpdateGroup,
  openAnnouncementDetail,
  dismissGroupAnnouncement,
  handleGroupNotifyMutedChange,
  handleAddMembers,
  canManageMember,
  handleMemberAction,
  handleGroupTabChange,
  openChatFile,
  openMessageMenu,
  handleRecallMessage,
  onPrivateInput,
  onGroupEnterKeydown,
  scrollToMessage,
  openImagePreview,
  formatTime,
  formatListTime,
  startResize,
  CHAT_MSG_TYPE,
  Search,
  MoreFilled,
  FullScreen,
  Setting,
  ChatDotRound,
  Bell,
  ArrowRight,
  formatSearchPreview,
  renderTextContent,
  fileDisplayName,
  groupAvatarStyle,
  avatarFallback,
  resolveChatAvatar,
} = useChatPage()
defineExpose({ groupInputRef, messageListRef, groupListRef })
</script>
