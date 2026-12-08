<script setup>
import { computed, nextTick } from 'vue'
import { useRoute } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import EmptyState from '../components/EmptyState.vue'
import Sheet from '../components/Sheet.vue'
import WorkCover from '../components/WorkCover.vue'
import { isReadable } from '../mock-data.js'
import { browseLocation, updateChapterLocation, workLocation } from '../locations.js'
import { destinationLocation, navigationForKind } from '../navigation.js'
import { usePreview } from '../prototype.js'
import { usePageSheet } from '../usePageSheet.js'

const route = useRoute()
const { favorites, savedPosition, savedChapters, removeChapterBookmark, readingHistory, removeHistory, clearHistory,
  startReading, notify, focusPage, workUpdates, workUpdateIssues, workUpdateReports, checkingWorkUpdates } = usePreview()
const { sheet, openSheet, closeSheet } = usePageSheet()
const { screen, origin } = route.meta
const { kind, historyLabel, favoriteViews } = navigationForKind(route.params.kind)
const inHistory = screen === 'history'
const inFavorites = route.meta.primary === 'favorites'
const belongsToKind = (work) => work.kind === kind.id
const kindFavorites = computed(() => favorites.value.filter(belongsToKind))
const kindChapters = computed(() => savedChapters.value.filter(({ work }) => belongsToKind(work)))
const kindHistory = computed(() => readingHistory.value.filter(({ work }) => belongsToKind(work)))
const removing = computed(() => kindHistory.value.find(({ work }) => sheet.value === `remove-history:${work.id}`)?.work)
const date = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'long' })
const time = new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
const dateTime = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const historyGroups = computed(() => {
  const groups = new Map()
  for (const entry of kindHistory.value) {
    const day = date.format(entry.updatedAt)
    if (!groups.has(day)) groups.set(day, [])
    groups.get(day).push(entry)
  }
  return [...groups]
})
const kindUpdates = computed(() => workUpdates.value.filter(({ work }) => belongsToKind(work)))
const kindIssues = computed(() => workUpdateIssues.value.filter(({ work }) => belongsToKind(work)))
const checking = computed(() => checkingWorkUpdates.has(kind.id))
const updateUnit = kind.units ? '章节' : kind.id === 'anime' ? '剧集' : '正片'
const updateStatus = computed(() => {
  if (checking.value) return `正在检查已收藏的${kind.label}…`
  const report = workUpdateReports.get(kind.id)
  if (!report) return ''
  const issues = kindIssues.value.length ? `，${kindIssues.value.length} 部作品未能检查` : ''
  return `检查完成：发现 ${report.found} 条更新，为 ${report.baselines} 部作品建立初始记录${issues}。`
})

function confirmHistoryRemoval() {
  if (sheet.value === 'clear-history') {
    clearHistory(kind.id)
    notify(`已清空${kind.label}历史`)
  } else if (removing.value) {
    removeHistory(removing.value.id)
    notify('已从历史移除')
  }
  closeSheet()
}

function removeSavedChapter(row) {
  const entry = kindChapters.value[row]
  const next = kindChapters.value[row + 1] ?? kindChapters.value[row - 1]
  removeChapterBookmark(entry.work, entry.chapterId)
  notify('已取消收藏章节')
  nextTick(() => focusPage(next ? `saved-chapter-${next.work.id}-${next.chapterId}` : 'favorite-view-chapters'))
}
</script>

<template>
  <section v-if="inHistory" :aria-label="historyLabel">
    <template v-if="kind.units">
      <div v-for="[day, entries] in historyGroups" :key="day" class="history-section">
        <h2>{{ day }}</h2>
        <ul class="history-list">
          <li v-for="{ work, position, updatedAt, unavailable } in entries" :key="work.id" class="history-card">
            <RouterLink class="history-work" :to="workLocation(origin, work)" :data-return-focus="`history-work-${work.id}`">
              <WorkCover :work="work" />
              <div class="row-copy">
                <span class="entry-eyebrow"><time :datetime="new Date(updatedAt).toISOString()">{{ time.format(updatedAt) }}</time></span>
                <strong>{{ work.title }}</strong>
                <span>{{ position.label }}</span>
                <span v-if="unavailable">{{ unavailable }}</span>
              </div>
            </RouterLink>
            <div class="history-actions">
              <button type="button" class="button soft continue-button" :aria-label="`继续阅读：${work.title}`"
                :disabled="Boolean(unavailable)" :data-return-focus="`continue-${work.id}`" @click="startReading(work)">继续阅读</button>
              <button type="button" class="icon-button" :aria-label="`从历史移除：${work.title}`" aria-haspopup="dialog"
                :data-return-focus="`remove-history-${work.id}`" @click="openSheet(`remove-history:${work.id}`)"><AppIcon name="delete" /></button>
            </div>
          </li>
        </ul>
      </div>
      <EmptyState v-if="!kindHistory.length" icon="history" :title="`还没有${kind.label}阅读记录`">
        <RouterLink class="button outline" :to="browseLocation(kind.id)">去浏览</RouterLink>
      </EmptyState>
      <Sheet v-if="(sheet === 'clear-history' && kindHistory.length) || removing"
        :title="removing ? '从历史移除' : `清空${kind.label}历史`" @dismiss="closeSheet">
        <p class="sheet-copy">{{ removing ? `从历史移除「${removing.title}」？` : `清空${kind.label}的阅读历史？` }}收藏和上次阅读位置会保留。</p>
        <div class="form-actions">
          <button type="button" class="button outline" data-sheet-focus @click="closeSheet">取消</button>
          <button type="button" class="button danger-fill" @click="confirmHistoryRemoval">{{ removing ? '移除' : '清空' }}</button>
        </div>
      </Sheet>
    </template>
    <EmptyState v-else icon="history" :title="`还没有${kind.label}观看记录`"
      description="外部播放器不会向原型回传观看记录。此处仅模拟打开提示，不启动播放器，也不写入观看历史。" />
  </section>

  <section v-else-if="inFavorites" :aria-label="screen === 'chapters' ? '已收藏章节' : '已收藏作品'">
    <nav v-if="favoriteViews.length" class="favorite-switch" aria-label="收藏视图">
      <RouterLink v-for="view in favoriteViews" :key="view.id" class="button outline"
        :class="{ soft: screen === view.id }" :to="destinationLocation('favorites', kind.id, view.id)"
        :data-return-focus="`favorite-view-${view.id}`">
        <AppIcon :name="view.icon" />{{ view.label }}
      </RouterLink>
    </nav>
    <template v-if="screen === 'chapters'">
      <ul v-if="kindChapters.length" class="history-list">
        <li v-for="({ work, chapterId, title }, row) in kindChapters" :key="`${work.id}:${chapterId}`" class="history-card">
          <RouterLink class="history-work" :to="workLocation('chapters', work, true, chapterId)"
            :data-return-focus="`saved-chapter-${work.id}-${chapterId}`">
            <WorkCover :work="work" />
            <div class="row-copy"><strong>{{ title }}</strong><span>{{ work.title }}</span></div>
            <AppIcon class="arrow-icon" name="chevron" />
          </RouterLink>
          <button type="button" class="icon-button" :aria-label="`取消收藏章节：${work.title} · ${title}`"
            title="取消收藏章节" @click="removeSavedChapter(row)"><AppIcon name="delete" /></button>
        </li>
      </ul>
      <EmptyState v-else icon="bookmark" title="还没有收藏章节" description="用作品详情或阅读器中的书签按钮收藏章节，不必先收藏作品。" />
    </template>
    <ul v-else-if="kindFavorites.length && favoriteViews.length" class="work-grid">
      <li v-for="work in kindFavorites" :key="work.id">
        <RouterLink class="work-tile" :to="workLocation(origin, work)" :data-return-focus="`favorite-${work.id}`">
          <WorkCover :work="work" />
          <span class="tile-name">{{ work.title }}</span>
          <span class="tile-caption">{{ savedPosition(work)?.label ?? '尚未阅读' }}</span>
        </RouterLink>
      </li>
    </ul>
    <ul v-else-if="kindFavorites.length" class="favorite-grid">
      <li v-for="work in kindFavorites" :key="work.id">
        <RouterLink class="favorite-card" :to="workLocation(origin, work)" :data-return-focus="`favorite-${work.id}`">
          <div class="favorite-art"><WorkCover :work="work" /></div>
          <div class="row-copy"><strong>{{ work.title }}</strong><span v-if="work.author">{{ work.author }}</span></div>
          <AppIcon class="arrow-icon" name="chevron" />
        </RouterLink>
      </li>
    </ul>
    <EmptyState v-else :icon="favoriteViews.length ? 'shelf' : 'bookmark'" :title="`还没有收藏${kind.label}`">
      <RouterLink class="button outline" :to="browseLocation(kind.id)">去浏览</RouterLink>
    </EmptyState>
  </section>

  <template v-else-if="screen === 'updates'">
    <p class="inline-state"><AppIcon name="info" />仅手动检查已收藏的{{ kind.label }}示例，不访问插件源。首次成功检查只记录已有内容；再次检查可能加入新的{{ updateUnit }}。</p>
    <p class="update-status" role="status">{{ updateStatus }}</p>
    <ul v-if="kindUpdates.length" class="history-list" :aria-label="`新增${updateUnit}`">
      <li v-for="{ work, chapterId, title, discoveredAt } in kindUpdates" :key="`${work.id}:${chapterId}`" class="history-card">
        <RouterLink class="history-work" :to="updateChapterLocation(work, chapterId)" :data-return-focus="`update-${work.id}-${chapterId}`">
          <WorkCover :work="work" />
          <div class="row-copy">
            <span class="entry-eyebrow"><time :datetime="new Date(discoveredAt).toISOString()">{{ dateTime.format(discoveredAt) }}</time></span>
            <strong>{{ work.title }}</strong><span>新增{{ updateUnit }}：{{ title }}</span>
          </div>
          <AppIcon class="arrow-icon" :name="isReadable(work) ? 'chevron' : 'external'" />
        </RouterLink>
      </li>
    </ul>
    <EmptyState v-else-if="!kindFavorites.length" icon="bookmark" :title="`还没有收藏${kind.label}`"
      :description="收藏作品后，才能检查这部作品的${updateUnit}。">
      <RouterLink class="button outline" :to="browseLocation(kind.id)">去浏览</RouterLink>
    </EmptyState>
    <EmptyState v-else-if="!checking" icon="refresh" :title="`暂无新增${updateUnit}`" />
    <section v-if="kindIssues.length" class="update-issues" aria-label="未能检查的作品">
      <h2 class="list-label">未能检查的作品</h2>
      <ul class="menu-list">
        <li v-for="{ work, reason } in kindIssues" :key="work.id">
          <RouterLink class="menu-card" :to="workLocation('updates', work)" :data-return-focus="`update-issue-${work.id}`">
            <AppIcon name="info" /><span class="row-copy"><strong>{{ work.title }}</strong><span>{{ reason }}</span></span><AppIcon class="arrow-icon" name="chevron" />
          </RouterLink>
        </li>
      </ul>
    </section>
  </template>
</template>
