<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import ChoiceGroup from '../components/ChoiceGroup.vue'
import EmptyState from '../components/EmptyState.vue'
import SearchField from '../components/SearchField.vue'
import Sheet from '../components/Sheet.vue'
import WorkCover from '../components/WorkCover.vue'
import { catalogLocation, workLocation } from '../locations.js'
import { kindById, pluginById, works, workTags } from '../mock-data.js'
import { usePreview } from '../prototype.js'
import { usePageSheet } from '../usePageSheet.js'

const route = useRoute()
const { catalogList, pluginSettings, isAvailable, goBack } = usePreview()
const { sheet, openSheet, closeSheet } = usePageSheet()
const plugin = pluginById(route.params.pluginId)
const kind = kindById(route.params.kind)
const { origin, screen } = route.meta
const search = screen === 'catalog-search'
const list = catalogList(kind.id, plugin.id, screen)
const settings = pluginSettings(plugin.id)
const visibleItems = computed(() => {
  const query = search ? list.submitted.trim().toLocaleLowerCase('zh-CN') : ''
  const items = works.filter((work) => work.plugin === plugin.id && work.kind === kind.id &&
    (!query || `${work.title} ${work.author}`.toLocaleLowerCase('zh-CN').includes(query)) &&
    (!list.tags.length || list.tags.some((tag) => workTags(work).includes(tag))))
  return settings.order === 'title' ? items.sort((a, b) => a.title.localeCompare(b.title, 'zh-CN')) : items
})
const layouts = [{ id: 'two', label: '两列' }, { id: 'three', label: '三列' }, { id: 'list', label: '列表' }]
const sortModes = [{ id: 'source', label: '来源顺序' }, { id: 'title', label: '按标题' }]
const page = ref(null)
const results = ref(null)
const firstVisible = ref(0)
const draftTags = ref([])
const draftOrder = ref('source')
let scroller
let observer

onMounted(() => {
  scroller = page.value?.closest('.app-content')
  scroller?.addEventListener('scroll', updateVisible, { passive: true })
  if (scroller) {
    observer = new ResizeObserver(updateVisible)
    observer.observe(scroller)
  }
  updateVisible()
})
onUnmounted(() => {
  scroller?.removeEventListener('scroll', updateVisible)
  observer?.disconnect()
})

watch([visibleItems, () => settings.layout], updateVisible, { flush: 'post' })
watch(sheet, (panel) => {
  if (panel === 'filters') draftTags.value = [...list.tags]
  if (panel === 'actions') draftOrder.value = settings.order
}, { immediate: true })

function updateVisible() {
  if (!results.value || !scroller) {
    firstVisible.value = 0
    return
  }
  const top = scroller.getBoundingClientRect().top
  const first = [...results.value.children].findIndex((row) => row.getBoundingClientRect().bottom > top + 1)
  firstVisible.value = first < 0 ? visibleItems.value.length : first + 1
}

function findWorks(query) {
  const term = query.trim()
  list.query = term
  list.submitted = term
  if (term) list.recent = [term, ...list.recent.filter((item) => item !== term)].slice(0, 5)
  if (scroller) scroller.scrollTop = 0
}

function applyFilters() {
  list.tags = [...draftTags.value]
  if (scroller) scroller.scrollTop = 0
  closeSheet()
}

function applySort() {
  settings.order = draftOrder.value
  if (scroller) scroller.scrollTop = 0
  closeSheet()
}
</script>

<template>
  <EmptyState v-if="!isAvailable(plugin)" icon="browse" title="插件当前不可用" description="请先安装此插件并启用它的来源。">
    <button type="button" class="button outline" @click="goBack">返回</button>
  </EmptyState>
  <section v-else ref="page" class="catalog-page" :class="{ 'catalog-search-page': search }" aria-label="作品目录">
    <template v-if="search">
      <SearchField v-model="list.query" label="搜索作品" submit focus-on-entry @search="findWorks" />
      <div v-if="!list.submitted && list.recent.length" class="query-history">
        <h2 class="list-label">最近搜索</h2>
        <ul><li v-for="term in list.recent" :key="term"><button type="button" class="button soft" @click="findWorks(term)">{{ term }}</button></li></ul>
      </div>
    </template>

    <ul v-if="(!search || list.submitted) && visibleItems.length" ref="results" class="catalog-works"
      :data-layout="settings.layout" :class="{ 'catalog-video': !kind.units }">
      <li v-for="work in visibleItems" :key="work.id">
        <RouterLink class="work-tile" :to="workLocation(origin, work)" :data-return-focus="`work-${work.id}`">
          <WorkCover :work="work" />
          <span class="catalog-tile-copy">
            <span class="tile-name">{{ work.title }}</span>
            <span v-if="work.author" class="tile-caption">{{ work.author }}</span>
          </span>
        </RouterLink>
      </li>
    </ul>
    <EmptyState v-else-if="!search || list.submitted" icon="image" :title="search ? '没有匹配的作品' : '暂无符合条件的作品'" />

    <div v-if="!search" class="catalog-dock" aria-label="目录操作">
      <span v-if="firstVisible" class="catalog-position">位置 {{ firstVisible }}</span>
      <RouterLink :to="catalogLocation(kind.id, plugin.id, true)" class="icon-button" aria-label="搜索作品" data-return-focus="catalog-search"><AppIcon name="search" /></RouterLink>
      <button v-if="plugin.catalogTags?.length" type="button" class="icon-button" :aria-label="`来源筛选${list.tags.length ? `，已选 ${list.tags.length} 项` : ''}`"
        :class="{ 'selected-control': list.tags.length }" aria-haspopup="dialog" @click="openSheet('filters')"><AppIcon name="tune" /></button>
    </div>

    <Sheet v-if="sheet === 'display' && !search" title="目录显示" translucent @dismiss="closeSheet">
      <ChoiceGroup v-model="settings.layout" :choices="layouts" title="目录布局" hide-title />
    </Sheet>
    <Sheet v-else-if="sheet === 'filters' && !search && plugin.catalogTags?.length" title="来源筛选" translucent @dismiss="closeSheet">
      <fieldset class="filter-bar">
        <legend class="visually-hidden">题材</legend>
        <label v-for="tag in plugin.catalogTags" :key="tag" class="choice-chip">
          <input v-model="draftTags" type="checkbox" :value="tag" /><span>{{ tag }}</span>
        </label>
      </fieldset>
      <div class="form-actions">
        <button type="button" class="button outline" @click="draftTags = []">重置</button>
        <button type="button" class="button primary" @click="applyFilters">应用</button>
      </div>
    </Sheet>
    <Sheet v-else-if="sheet === 'actions' && plugin.catalogAction" :title="plugin.catalogAction" translucent @dismiss="closeSheet">
      <p class="subtle">由 {{ plugin.name }} 提供</p>
      <ChoiceGroup v-model="draftOrder" :choices="sortModes" title="排序" hide-title />
      <div class="form-actions"><button type="button" class="button primary" @click="applySort">应用</button></div>
    </Sheet>
  </section>
</template>
