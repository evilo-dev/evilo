<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import ChoiceGroup from '../components/ChoiceGroup.vue'
import ComicPage from '../components/ComicPage.vue'
import EmptyState from '../components/EmptyState.vue'
import Sheet from '../components/Sheet.vue'
import { browseLocation, workLocation } from '../locations.js'
import { chapterGroups, kindById, pluginById, workById } from '../mock-data.js'
import { novelSection } from '../reader-data.js'
import { usePreview } from '../prototype.js'
import { usePageSheet } from '../usePageSheet.js'

const route = useRoute()
const router = useRouter()
const { browseKind, goBack, readerOptions, recordReading, savedPosition, chaptersFor, pluginUnavailableReason,
  isChapterBookmarked, toggleChapterBookmark, notify } = usePreview()
const { sheet, openSheet, closeSheet } = usePageSheet()
const work = workById(route.params.workId)
const unavailable = pluginUnavailableReason(pluginById(work.plugin))
const kind = kindById(work.kind)
const exitPlugin = ['browse', 'search'].includes(route.meta.origin) ? browseLocation(browseKind.value) : null
const manga = work.kind === 'manga'
const options = readerOptions[work.kind]
const chapters = chaptersFor(work)
const groups = chapterGroups(chapters)
const requestedId = route.params.chapterId
const requestedIndex = chapters.findIndex(({ id }) => id === requestedId)
const saved = savedPosition(work, chapters)
const missingChapter = !chapters.length || (requestedId ? requestedIndex === -1 : saved?.cursor === null)
const showDetails = missingChapter || (unavailable && ['updates', 'chapters'].includes(route.meta.origin))
const cursor = ref(requestedId ? Math.max(requestedIndex, 0) * kind.units : saved?.cursor ?? 0)
const chapter = computed(() => Math.floor(cursor.value / kind.units))
const bookmarked = computed(() => isChapterBookmarked(work, chapters[chapter.value]?.id))
const artIndex = computed(() => {
  const index = work.chapters.findIndex(({ id }) => id === chapters[chapter.value]?.id)
  return index === -1 ? work.chapters.length : index
})
const unit = computed(() => cursor.value % kind.units)
const group = computed(() => groups.findIndex(({ chapters }) => chapters.some(({ index }) => index === chapter.value)))
const chapterList = computed(() => groups[group.value].chapters)
const ordinal = computed(() => chapterList.value.findIndex(({ index }) => index === chapter.value))
const continuous = computed(() => options.mode === 'scroll')
const units = Array.from({ length: kind.units }, (_, index) => index)
const displayUnits = computed(() => continuous.value ? units : [unit.value])
const label = computed(() => `${unit.value + 1} / ${kind.units} ${kind.unit}`)
const viewport = ref(null)
const toolbar = ref(null)
const restoreControl = ref(null)
const dock = ref(null)
const controls = ref(true)
const pickerGroup = ref(group.value)
const draftUnit = ref(null)
const dragging = ref(false)
const visibleUnit = computed(() => draftUnit.value ?? unit.value)
const textStyle = computed(() => manga ? undefined : ({
  '--reader-font-size': `${options.size / 16}rem`, '--reader-line-height': options.spacing, '--reader-margin': `${options.margin}px`,
}))
let scrollFrame = 0
let sizeObserver
let pointerStart = null
let ignoreClick = false
let ignoreClickTimer

const groupChoices = groups.map(({ label: name, chapters }, id) => ({ id, label: `${name} · ${chapters.length}` }))
const modes = [{ id: 'scroll', label: '连续滚动' }, { id: 'paged', label: '分页' }]
const directions = [{ id: 'ltr', label: '从左到右' }, { id: 'rtl', label: '从右到左' }]
const palettes = [{ id: 'system', label: '跟随应用' }, { id: 'light', label: '浅色' }, { id: 'dark', label: '深色' }]
const fits = [{ id: 'page', label: '适应整页' }, { id: 'width', label: '适应宽度' }]

onMounted(() => {
  if (showDetails) {
    const target = workLocation(route.meta.origin, work)
    router.replace({ ...target, query: missingChapter ? { missingChapter: '1' } : { chapter: requestedId } })
    return
  }
  if (unavailable) return
  recordReading(work, chapters[chapter.value].id, unit.value)
  alignScroll()
  sizeObserver = new ResizeObserver(() => {
    if (continuous.value) alignScroll()
  })
  sizeObserver.observe(viewport.value)
})
onUnmounted(() => {
  sizeObserver?.disconnect()
  cancelAnimationFrame(scrollFrame)
  window.clearTimeout(ignoreClickTimer)
})
watch(sheet, (panel) => { if (panel === 'chapters') pickerGroup.value = group.value }, { immediate: true })
watch([continuous, () => options.fit, () => options.size, () => options.margin, () => options.spacing], alignScroll, { flush: 'post' })

function scrollInset(scroller) {
  return Number.parseFloat(getComputedStyle(scroller).scrollPaddingTop) || 0
}

function alignScroll() {
  cancelAnimationFrame(scrollFrame)
  const scroller = viewport.value
  if (!scroller) return
  const item = scroller.querySelector(`[data-unit="${unit.value}"]`)
  scroller.scrollTop = continuous.value && item ? item.offsetTop - scrollInset(scroller) : 0
}

function setCursor(next) {
  if (cursor.value === next) return
  cursor.value = next
  recordReading(work, chapters[chapter.value].id, unit.value)
}

function resetScrubber() {
  dragging.value = false
  draftUnit.value = null
}

async function jump(chapterIndex, unitIndex = 0) {
  resetScrubber()
  setCursor(chapterIndex * kind.units + unitIndex)
  await nextTick()
  alignScroll()
}

function syncScroll() {
  if (!continuous.value || !viewport.value) return
  cancelAnimationFrame(scrollFrame)
  scrollFrame = requestAnimationFrame(() => {
    const scroller = viewport.value
    if (!continuous.value || !scroller) return
    const line = scroller.scrollTop + scrollInset(scroller) + 1
    const items = [...scroller.querySelectorAll('[data-unit]')]
    const active = items.findLast((item) => item.offsetTop <= line)
    if (active) setCursor(chapter.value * kind.units + Number(active.dataset.unit))
  })
}

function moveChapter(delta) {
  const target = chapterList.value[ordinal.value + delta]
  if (target) jump(target.index)
}

function movePage(delta) {
  if (unit.value + delta >= kind.units) moveChapter(1)
  else if (unit.value + delta < 0) {
    const previous = chapterList.value[ordinal.value - 1]
    if (previous) jump(previous.index, kind.units - 1)
  } else jump(chapter.value, unit.value + delta)
}

function pickChapter(index) {
  closeSheet()
  if (index !== chapter.value) jump(index)
}

function commitUnit(event) {
  jump(chapter.value, Number(event.target.value))
}

async function setControls(show) {
  const focus = document.activeElement
  const restoreFocus = !show && (toolbar.value?.contains(focus) || dock.value?.contains(focus))
  controls.value = show
  await nextTick()
  if (restoreFocus) restoreControl.value?.focus()
}

function toggleControls(event) {
  if (ignoreClick || window.getSelection()?.toString()) return
  setControls(!controls.value)
  if (event.detail > 0) viewport.value?.focus({ preventScroll: true })
}

function readerKey(event) {
  if (event.key === 'Enter' || (event.key === ' ' && !continuous.value)) {
    event.preventDefault()
    setControls(!controls.value)
  } else if (!continuous.value && ['ArrowLeft', 'ArrowRight'].includes(event.key)) {
    event.preventDefault()
    const forward = options.direction === 'rtl' ? 'ArrowLeft' : 'ArrowRight'
    movePage(event.key === forward ? 1 : -1)
  }
}

function beginSwipe(event) {
  if (!continuous.value && event.isPrimary && event.pointerType !== 'mouse') {
    pointerStart = { id: event.pointerId, x: event.clientX, y: event.clientY }
  }
}

function endSwipe(event) {
  const start = pointerStart
  pointerStart = null
  if (!start || start.id !== event.pointerId) return
  const dx = event.clientX - start.x
  if (Math.abs(dx) < 44 || Math.abs(dx) < Math.abs(event.clientY - start.y) * 1.4) return
  ignoreClick = true
  window.clearTimeout(ignoreClickTimer)
  ignoreClickTimer = window.setTimeout(() => { ignoreClick = false }, 250)
  movePage((dx < 0) === (options.direction === 'ltr') ? 1 : -1)
}

async function revealToolbar() {
  await setControls(true)
  toolbar.value?.querySelector('button')?.focus()
}

function bookmarkChapter() {
  const id = chapters[chapter.value].id
  notify(toggleChapterBookmark(work, id) ? '已收藏章节' : '已取消收藏章节')
}
</script>

<template>
  <section v-if="unavailable || missingChapter" class="reader-unavailable detail-content">
    <h1 tabindex="-1" data-page-title>{{ work.title }}</h1>
    <EmptyState icon="book" :title="missingChapter ? '此章节已失效' : unavailable">
      <button type="button" class="button outline" @click="goBack">返回</button>
    </EmptyState>
  </section>
  <section v-else class="reader-view" :data-palette="options.palette" :data-manga="manga" :data-mode="options.mode" aria-label="阅读器">
    <div ref="viewport" class="reader-scroll" tabindex="0" aria-label="阅读内容" @scroll.passive="syncScroll"
      @keydown.self="readerKey" @click="toggleControls" @pointerdown="beginSwipe" @pointerup="endSwipe" @pointercancel="pointerStart = null">
      <div class="reader-strip" :data-continuous="continuous" :data-fit="manga ? options.fit : undefined" :style="textStyle">
        <section v-for="index in displayUnits" :key="`${chapter}-${index}`" class="reading-unit" :data-unit="index">
          <ComicPage v-if="manga" :work="work" :chapter="artIndex" :unit="index" />
          <div v-else class="novel-text">
            <h2 v-if="index === 0">{{ chapters[chapter].title }}</h2>
            <p v-for="(paragraph, paragraphIndex) in novelSection(work, chapters[chapter].id, index)" :key="paragraphIndex">{{ paragraph }}</p>
          </div>
        </section>
      </div>
    </div>

    <header v-show="controls" ref="toolbar" class="reader-toolbar">
      <div class="reader-toolbar-inner">
        <button type="button" class="icon-button" aria-label="返回" @click="goBack"><AppIcon name="back" /></button>
        <div class="reader-title">
          <h1 tabindex="-1" data-page-title>{{ work.title }}</h1>
          <p>{{ chapters[chapter].title }}</p>
        </div>
        <button type="button" class="icon-button chapter-bookmark" aria-label="收藏当前章节"
          :title="bookmarked ? '取消收藏章节' : '收藏章节'" :aria-pressed="bookmarked" @click="bookmarkChapter"><AppIcon name="bookmark" /></button>
        <button type="button" class="icon-button" aria-label="目录" aria-haspopup="dialog" @click="openSheet('chapters')"><AppIcon name="list" /></button>
        <button type="button" class="icon-button" aria-label="阅读设置" aria-haspopup="dialog" @click="openSheet('reader-settings')"><AppIcon :name="manga ? 'settings' : 'font'" /></button>
        <RouterLink v-if="exitPlugin" :to="exitPlugin" replace class="icon-button" aria-label="退出插件"><AppIcon name="close" /></RouterLink>
      </div>
    </header>

    <div v-show="controls" ref="dock" class="reader-dock" aria-label="阅读进度">
      <ol v-if="manga" class="reader-thumbnails" :dir="options.direction" aria-label="页面缩略图">
        <li v-for="index in units" :key="index">
          <button type="button" class="reader-thumb" :aria-label="`第 ${index + 1} 页`" :aria-current="index === unit ? 'page' : undefined" @click="jump(chapter, index)">
            <ComicPage :work="work" :chapter="artIndex" :unit="index" decorative />
          </button>
        </li>
      </ol>
      <p v-if="manga && unit === kind.units - 1" class="reader-chapter-end">本章最后一页</p>
      <div class="reader-progress">
        <button class="icon-button" type="button" aria-label="上一章" :disabled="ordinal === 0" @click="moveChapter(-1)"><AppIcon name="left" /></button>
        <div class="reader-slider">
          <span>{{ visibleUnit + 1 }} / {{ kind.units }} {{ kind.unit }}</span>
          <input type="range" min="0" :max="kind.units - 1" step="1" :value="visibleUnit" :aria-label="`跳到指定${kind.unit}`"
            :aria-valuetext="`第 ${visibleUnit + 1} ${kind.unit}`" @input="draftUnit = Number($event.target.value)" @change="commitUnit"
            @pointerdown="dragging = true" @pointerup="dragging = false" @pointercancel="resetScrubber" @blur="resetScrubber" />
          <span>第 {{ ordinal + 1 }} / {{ chapterList.length }} 章</span>
          <div v-if="manga && dragging" class="reader-scrub-preview" :style="{ '--preview-progress': `${visibleUnit / (kind.units - 1) * 100}%` }" aria-hidden="true">
            <ComicPage :work="work" :chapter="artIndex" :unit="visibleUnit" decorative />
          </div>
        </div>
        <button class="icon-button" type="button" aria-label="下一章" :disabled="ordinal === chapterList.length - 1" @click="moveChapter(1)"><AppIcon name="chevron" /></button>
      </div>
    </div>

    <template v-if="!controls">
      <span v-if="options.indicator" class="reader-indicator">{{ label }}</span>
      <button ref="restoreControl" type="button" class="icon-button reader-reveal" aria-label="显示阅读控件" @click="revealToolbar"><AppIcon name="tune" /></button>
    </template>

    <Sheet v-if="sheet === 'chapters'" title="章节" translucent hide-title @dismiss="closeSheet">
      <ChoiceGroup v-if="groups.length > 1" v-model="pickerGroup" :choices="groupChoices" title="章节分组" hide-title />
      <ol class="reader-chapters">
        <li v-for="({ title, index }, row) in groups[pickerGroup].chapters" :key="index">
          <button class="reader-chapter" type="button" :aria-current="chapter === index ? 'true' : undefined"
            :data-sheet-focus="chapter === index ? '' : undefined" @click="pickChapter(index)">
            <span class="row-copy"><strong>{{ title }}</strong><span>第 {{ row + 1 }} 章</span></span>
            <AppIcon v-if="chapter === index" name="check" />
          </button>
        </li>
      </ol>
      <div class="form-actions"><button class="button outline" type="button" @click="closeSheet">取消</button></div>
    </Sheet>
    <Sheet v-else-if="sheet === 'reader-settings'" title="阅读设置" translucent @dismiss="closeSheet">
      <ChoiceGroup v-model="options.mode" :choices="modes" title="阅读模式" />
      <ChoiceGroup v-if="!continuous" v-model="options.direction" :choices="directions" title="翻页方向" />
      <ChoiceGroup v-if="manga" v-model="options.fit" :choices="fits" title="图片缩放" />
      <div v-else class="reader-text-settings">
        <label class="reader-range">字号 <output>{{ options.size }}</output><input v-model.number="options.size" type="range" min="15" max="30" step="1" /></label>
        <label class="reader-range">行距 <output>{{ options.spacing.toFixed(1) }}</output><input v-model.number="options.spacing" type="range" min="1.4" max="2.6" step="0.1" /></label>
        <label class="reader-range">页边距 <output>{{ options.margin }}</output><input v-model.number="options.margin" type="range" min="12" max="40" step="4" /></label>
      </div>
      <ChoiceGroup v-model="options.palette" :choices="palettes" title="阅读颜色" />
      <label class="setting-line">
        <span>隐藏控件时显示页码</span>
        <span class="switch-control"><input v-model="options.indicator" type="checkbox" role="switch" /><span class="switch-track" aria-hidden="true"></span></span>
      </label>
    </Sheet>
  </section>
</template>
