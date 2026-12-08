<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import ChoiceGroup from '../components/ChoiceGroup.vue'
import Sheet from '../components/Sheet.vue'
import WorkCover from '../components/WorkCover.vue'
import { sourcePluginLocation, sourcesLocation } from '../locations.js'
import { chapterGroups, isReadable, kindById, pluginById, workById, workTags } from '../mock-data.js'
import { usePreview } from '../prototype.js'
import { usePageSheet } from '../usePageSheet.js'

const route = useRoute()
const { goBack, notify, isFavorite, toggleFavorite, savedPosition, chaptersFor, startReading, workHeader, workGroups,
  sourceFor, pluginUnavailableReason, isChapterBookmarked, toggleChapterBookmark } = usePreview()
const { sheet, openSheet, closeSheet } = usePageSheet()
const work = workById(route.params.workId)
const kind = kindById(work.kind)
const plugin = pluginById(work.plugin)
const readable = isReadable(work)
const unavailable = computed(() => pluginUnavailableReason(plugin))
const recovery = computed(() => {
  const source = sourceFor(plugin.source)
  const state = { returnToWork: route.fullPath }
  if (!source) return { to: { ...sourcesLocation(), state }, label: '查看插件源' }
  if (!source.enabled) return {
    to: { ...sourcesLocation('source-settings', { sourceId: source.id }), state }, label: '来源设置',
  }
  return { to: { ...sourcePluginLocation(plugin), state }, label: '插件详情' }
})
const position = computed(() => savedPosition(work))
const saved = computed(() => isFavorite(work))
const chapters = computed(() => chaptersFor(work))
const targetId = computed(() => route.params.chapterId ||
  (['updates', 'chapters'].includes(route.meta.origin) ? route.query.chapter : undefined))
const targetChapter = computed(() => chapters.value.find(({ id }) => id === targetId.value))
const missingChapter = computed(() => Boolean(route.query.missingChapter === '1' || (targetId.value && !targetChapter.value)))
const groups = computed(() => chapterGroups(chapters.value))
const groupChoices = computed(() => groups.value.map(({ label, chapters }, id) => ({ id, label: `${label} · ${chapters.length}` })))
const activeGroup = computed({
  get: () => groups.value[workGroups[work.id]] ? workGroups[work.id] : 0,
  set: (group) => { workGroups[work.id] = group },
})
const unitLabel = readable ? '章' : work.kind === 'anime' ? '集' : '部正片'
const layouts = [{ id: 'hero', label: '全宽封面' }, { id: 'compact', label: '紧凑封面' }]
const zoomed = ref(false)

function setFavorite() {
  toggleFavorite(work)
  notify(saved.value ? '已加入收藏' : '已移出收藏')
}

function bookmarkChapter(chapterId) {
  notify(toggleChapterBookmark(work, chapterId) ? '已收藏章节' : '已取消收藏章节')
}

function openCover() {
  zoomed.value = false
  openSheet('cover')
}

function openChapter(chapterId) {
  const chapter = chapters.value.find(({ id }) => id === chapterId)
  if (!chapter || unavailable.value) return
  if (readable) startReading(work, chapter.id)
  else notify(`模拟外部打开「${chapter.title}」，未启动播放器。`)
}

onMounted(() => {
  if (route.name === 'update-episode' && targetChapter.value && !missingChapter.value) openChapter(targetChapter.value.id)
})
</script>

<template>
  <article class="work-detail" :data-header="workHeader">
    <header v-if="workHeader === 'hero'" class="detail-hero">
      <button class="detail-hero-cover" type="button" :aria-label="`查看${work.title}的封面`" aria-haspopup="dialog" @click="openCover">
        <WorkCover :work="work" crop />
      </button>
      <div class="detail-hero-bar">
        <button class="icon-button" type="button" aria-label="返回" @click="goBack"><AppIcon name="back" /></button>
        <button class="icon-button" type="button" aria-label="详情显示设置" aria-haspopup="dialog" @click="openSheet('work-display')"><AppIcon name="settings" /></button>
      </div>
      <div class="detail-hero-title"><h1 tabindex="-1" data-page-title>{{ work.title }}</h1></div>
    </header>

    <div class="detail-content">
      <div class="work-metadata">
        <button v-if="workHeader === 'compact'" class="compact-cover" :class="{ 'compact-video-cover': !readable }"
          type="button" :aria-label="`查看${work.title}的封面`" aria-haspopup="dialog" @click="openCover">
          <WorkCover :work="work" :crop="readable" />
        </button>
        <div class="metadata-copy">
          <div class="work-byline">
            <span v-if="work.author">{{ readable ? '作者' : '主创' }}：{{ work.author }}</span>
            <span>来源：{{ plugin.name }}</span>
          </div>
          <ul class="tag-row" aria-label="作品信息">
            <li class="media-label"><AppIcon :name="kind.icon" />{{ kind.label }}</li>
            <li class="media-label">{{ chapters.length }} {{ unitLabel }}</li>
            <li v-for="tag in workTags(work)" :key="tag" class="media-label">{{ tag }}</li>
          </ul>
          <p class="work-description">{{ work.description }}</p>
        </div>
      </div>

      <p v-if="missingChapter" class="inline-state work-availability" role="status">
        <AppIcon name="info" />此章节或剧集已失效，请在作品详情中重新选择。
      </p>
      <div v-if="unavailable" class="inline-state work-availability">
        <AppIcon name="info" />
        <div class="row-copy"><strong>{{ unavailable }}</strong><span v-if="position">上次读到：{{ position.label }}</span></div>
        <RouterLink class="button outline" :to="recovery.to" data-return-focus="work-recovery">{{ recovery.label }}</RouterLink>
      </div>
      <p v-if="!unavailable && position?.cursor === null && !missingChapter" class="inline-state work-availability">
        <AppIcon name="info" />{{ position.label }}，请重新选择章节。
      </p>
      <div class="work-actions">
        <button v-if="!unavailable && readable && targetChapter && !missingChapter" type="button" class="button primary"
          data-return-focus="target-chapter" @click="openChapter(targetChapter.id)">
          <AppIcon name="book" />阅读：{{ targetChapter.title }}
        </button>
        <button v-else-if="!unavailable && position && position.cursor !== null && !missingChapter" type="button" class="button outline resume-button"
          data-return-focus="start-reading" @click="startReading(work)">
          <AppIcon name="book" /><span>继续阅读</span><span class="subtle">{{ position.label }}</span>
        </button>
        <button v-else-if="!unavailable && !readable && !missingChapter && chapters.length" type="button" class="button primary"
          @click="openChapter((targetChapter ?? chapters[0]).id)">
          <AppIcon name="external" />{{ targetChapter ? `模拟打开：${targetChapter.title}` : '模拟外部打开' }}
        </button>
        <button type="button" class="button soft" :aria-pressed="saved" @click="setFavorite">
          <AppIcon :name="saved ? 'check' : 'bookmark'" />{{ saved ? '已收藏' : '收藏' }}
        </button>
      </div>

      <section v-if="!unavailable && groups.length" class="chapter-section" :aria-label="readable ? '章节' : work.kind === 'anime' ? '剧集' : '正片'">
        <ChoiceGroup v-if="groups.length > 1" v-model="activeGroup" :choices="groupChoices" title="章节分组" hide-title />
        <ol class="chapter-list">
          <li v-for="({ title, id }, ordinal) in groups[activeGroup].chapters" :key="id">
            <button type="button" class="chapter-row" :aria-current="targetChapter?.id === id ? 'true' : undefined"
              :aria-label="readable ? undefined : `模拟外部打开：${title}`"
              :data-return-focus="readable ? `chapter-${id}` : undefined" @click="openChapter(id)">
              <span class="chapter-number">{{ String(ordinal + 1).padStart(2, '0') }}</span>
              <span>{{ title }}</span><AppIcon :name="readable ? 'chevron' : 'external'" class="arrow-icon" />
            </button>
            <button v-if="readable" class="icon-button chapter-bookmark" type="button" :aria-label="`收藏章节：${title}`"
              :title="isChapterBookmarked(work, id) ? '取消收藏章节' : '收藏章节'"
              :aria-pressed="isChapterBookmarked(work, id)" @click="bookmarkChapter(id)"><AppIcon name="bookmark" /></button>
          </li>
        </ol>
      </section>
    </div>
  </article>

  <Sheet v-if="sheet === 'work-display'" title="详情显示" translucent @dismiss="closeSheet">
    <ChoiceGroup v-model="workHeader" :choices="layouts" title="封面布局" hide-title />
  </Sheet>
  <Sheet v-else-if="sheet === 'cover'" :title="`${work.title}的封面`" fullscreen hide-title @dismiss="closeSheet">
    <div class="cover-preview-bar">
      <button type="button" class="icon-button" aria-label="关闭封面" data-sheet-focus @click="closeSheet"><AppIcon name="back" /></button>
      <button type="button" class="button soft" :aria-pressed="zoomed" @click="zoomed = !zoomed"><AppIcon name="fullscreen" />{{ zoomed ? '适应屏幕' : '放大' }}</button>
    </div>
    <div class="cover-preview-canvas" :data-zoom="zoomed">
      <WorkCover :work="work" />
    </div>
  </Sheet>
</template>
