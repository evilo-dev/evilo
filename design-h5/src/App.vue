<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from './components/AppIcon.vue'
import { browseLocation, catalogLocation, originLocation, pluginManagementLocation, sourcesLocation, workLocation } from './locations.js'
import { kinds, pluginById, workById } from './mock-data.js'
import { destinationLocation, navigationForKind } from './navigation.js'
import { providePreview } from './prototype.js'
import { usePageSheet } from './usePageSheet.js'

const route = useRoute()
const router = useRouter()
const { browseKind: mediaKind, theme, workHeader, installations, sources, sourceFor, checkSources, canCheckPluginVersions,
  checkPluginVersions, isAvailable, readingHistory, favorites, checkingWorkUpdates, checkWorkUpdates } =
  providePreview({ goBack, notify, focusPage })
const { sheet, openSheet, closeSheet } = usePageSheet()
const systemScheme = window.matchMedia('(prefers-color-scheme: dark)')
const systemDark = ref(systemScheme.matches)
const resolvedTheme = computed(() => theme.value === 'system' ? (systemDark.value ? 'dark' : 'light') : theme.value)
const screen = computed(() => route.meta.screen)
const navigation = computed(() => navigationForKind(route.meta.primary ? route.params.kind : mediaKind.value))
const activeKind = computed(() => navigation.value.kind)
const activeIndex = computed(() => navigation.value.items.findIndex(({ id }) => id === route.meta.primary))
const currentDestination = computed(() => navigation.value.items[activeIndex.value])
const showHeader = computed(() => screen.value !== 'reader' && (screen.value !== 'work' || workHeader.value === 'compact'))
const activePopup = computed(() => popupName(route))
const hasKindHistory = computed(() => readingHistory.value.some(({ work }) => work.kind === activeKind.value.id))
const hasKindFavorites = computed(() => favorites.value.some((work) => work.kind === activeKind.value.id))
const source = computed(() => sourceFor(route.params.sourceId))
const plugin = computed(() => pluginById(route.params.pluginId))
const catalogScreen = computed(() => screen.value === 'catalog' || screen.value === 'catalog-search')
const titles = {
  'plugin-management': '插件管理', sources: '插件源', 'source-add': '添加插件源', 'source-settings': '来源设置',
  settings: '设置', about: '关于',
}
const title = computed(() => {
  switch (screen.value) {
    case 'catalog':
    case 'plugin': return plugin.value.name
    case 'catalog-search': return '搜索'
    case 'source-catalog': return source.value?.name ?? '插件源'
    case 'work':
    case 'reader': return workById(route.params.workId).title
    case 'history': return navigation.value.historyLabel
    default: return currentDestination.value?.label ?? titles[screen.value]
  }
})

const frame = ref(null)
const scroller = ref(null)
const pageTitle = ref(null)
const capsule = ref(null)
const dockHidden = ref(false)
const notice = ref('')
const noticeId = ref(0)
let noticeTimer
const snapshots = new Map()
let lastActivation = null
let currentPosition = router.options.history.state.position
let pageDirection = 0
let replacingBackPath
let popupClosing = false
let lastScrollTop = 0
let scrollRun = 0
const dockTop = 32
const hideDistance = 40
const revealDistance = 24

function notify(message) {
  window.clearTimeout(noticeTimer)
  notice.value = message
  noticeId.value++
  noticeTimer = window.setTimeout(() => { notice.value = '' }, 2800)
}

function popupName(location) {
  if (!location.meta.primary || location.query.panel) return null
  if (location.query.types === '1') return 'type'
  return location.query.menu === 'more' ? 'more' : null
}

function rememberActivation(event) {
  const key = event.target instanceof Element ? event.target.closest('[data-return-focus]')?.dataset.returnFocus : null
  lastActivation = !event.metaKey && !event.ctrlKey && !event.shiftKey && !event.altKey && key
    ? { path: route.path, key }
    : null
}

const stopSaving = router.beforeEach((to, from) => {
  if (to.path === from.path) return
  const popup = popupName(from)
  const focused = document.activeElement?.closest('[data-return-focus]')?.dataset.returnFocus
  snapshots.set(from.path, {
    scrollTop: scroller.value?.scrollTop ?? 0,
    focus: popup ? `${popup}-trigger` : lastActivation?.path === from.path ? lastActivation.key : focused,
  })
  lastActivation = null
})

const stopMotion = router.afterEach((to, from, failure) => {
  const position = router.options.history.state.position
  if (!failure && to.path !== from.path) {
    if (to.meta.primary && from.meta.primary) {
      const slots = navigationForKind(to.params.kind).items
      const fromIndex = slots.findIndex(({ id }) => id === from.meta.primary)
      const toIndex = slots.findIndex(({ id }) => id === to.meta.primary)
      pageDirection = to.params.kind === from.params.kind && fromIndex >= 0 && toIndex >= 0
        ? Math.sign(toIndex - fromIndex) : 0
    } else {
      pageDirection = position < currentPosition || to.path === replacingBackPath ? -1 : 1
    }
  }
  replacingBackPath = undefined
})

function orientPage(element) {
  const direction = getComputedStyle(frame.value ?? document.documentElement).direction === 'rtl' ? -1 : 1
  // A transformed catalog scroller would also move its fixed controls.
  element.dataset.directional = String(pageDirection !== 0 && element.dataset.screen !== 'catalog')
  const incoming = pageDirection < 0 ? 28 : 56
  const outgoing = pageDirection < 0 ? 56 : 28
  element.style.setProperty('--page-enter-offset', `${pageDirection * direction * incoming}px`)
  element.style.setProperty('--page-leave-offset', `${-pageDirection * direction * outgoing}px`)
}

function retirePage(element) {
  orientPage(element)
  element.inert = true
}

function retireCapsule(element) {
  element.inert = true
}

function canFocus(element) {
  return element instanceof HTMLElement && element.getClientRects().length > 0 && !element.closest('[inert]') && !element.matches(':disabled')
}

function focusPage(key, entering = false) {
  const candidates = key ? frame.value?.querySelectorAll(`[data-return-focus="${CSS.escape(key)}"]`) : []
  const target = Array.from(candidates ?? []).find(canFocus)
  if (target) {
    target.focus({ preventScroll: true })
    if (scroller.value?.contains(target)) {
      target.scrollIntoView({ block: 'nearest' })
      lastScrollTop = scroller.value.scrollTop
      scrollRun = 0
    }
  } else {
    const initial = entering ? scroller.value?.querySelector('[data-entry-focus]') : null
    const heading = pageTitle.value ?? scroller.value?.querySelector('[data-page-title]')
    const focus = [initial, heading, scroller.value].find(canFocus)
    focus?.focus({ preventScroll: true })
  }
}

function revealDock() {
  dockHidden.value = false
  scrollRun = 0
}

function revealSelectedSlot() {
  const slots = capsule.value?.querySelector('.nav-slots')
  const selected = slots?.querySelector('[aria-current="page"]')
  if (!selected || slots.scrollWidth <= slots.clientWidth) return
  const viewport = slots.getBoundingClientRect()
  const slot = selected.getBoundingClientRect()
  if (slot.left < viewport.left) slots.scrollLeft += slot.left - viewport.left
  else if (slot.right > viewport.right) slots.scrollLeft += slot.right - viewport.right
}

function trackPrimaryScroll(event) {
  const list = event.target
  if (!currentDestination.value || list !== scroller.value) return
  const top = Math.max(0, Math.min(list.scrollTop, list.scrollHeight - list.clientHeight))
  const delta = Math.max(top, dockTop) - Math.max(lastScrollTop, dockTop)
  lastScrollTop = top
  if (activePopup.value || sheet.value) {
    scrollRun = 0
    return
  }
  if (top <= dockTop || capsule.value?.querySelector(':focus-visible')) {
    revealDock()
    return
  }
  if (!delta) return
  scrollRun = Math.sign(delta) === Math.sign(scrollRun) ? scrollRun + delta : delta
  if (!dockHidden.value && scrollRun >= hideDistance) {
    dockHidden.value = true
    scrollRun = 0
  } else if (dockHidden.value && scrollRun <= -revealDistance) revealDock()
}

function updateSystemScheme(event) {
  systemDark.value = event.matches
}

async function focusPopup() {
  const popup = activePopup.value
  if (!popup) return
  await nextTick()
  if (activePopup.value !== popup) return
  const panel = capsule.value?.querySelector(popup === 'type' ? '#media-types' : '#more-options')
  const target = panel?.querySelector('[aria-current]') ?? panel?.querySelector('button, a[href]')
  target?.focus()
}

onMounted(() => {
  systemScheme.addEventListener('change', updateSystemScheme)
  window.addEventListener('resize', revealSelectedSlot)
  revealSelectedSlot()
  document.title = `${title.value} · evilo`
  if (activePopup.value) focusPopup()
  else if (!sheet.value) scroller.value?.querySelector('[data-entry-focus]')?.focus({ preventScroll: true })
})
onUnmounted(() => {
  systemScheme.removeEventListener('change', updateSystemScheme)
  window.removeEventListener('resize', revealSelectedSlot)
  window.clearTimeout(noticeTimer)
  stopSaving()
  stopMotion()
})

watch([() => route.path, activePopup, sheet, () => route.fullPath], ([path, popup, panel], [previousPath, wasPopup, previousPanel]) => {
  const changed = path !== previousPath
  const position = router.options.history.state.position
  const returning = changed && position < currentPosition
  const snapshot = snapshots.get(path)
  currentPosition = position
  popupClosing = false
  if (changed) {
    scroller.value.scrollTop = snapshot?.scrollTop ?? 0
    document.title = `${title.value} · evilo`
    revealSelectedSlot()
  }
  if (changed || popup || panel || wasPopup || previousPanel) {
    lastScrollTop = scroller.value.scrollTop
    scrollRun = 0
    if (changed || popup || (!panel && lastScrollTop <= dockTop)) revealDock()
  }
  if (popup) {
    if (popup !== wasPopup || changed) focusPopup()
    return
  }
  if (panel) return
  if (wasPopup && currentDestination.value) focusPage(`${wasPopup}-trigger`)
  else if (changed && (returning || !currentDestination.value ||
    !capsule.value?.querySelector('.nav-items .nav-control:focus-visible'))) {
    focusPage(returning ? snapshot?.focus : null, !returning)
  }
  else if (previousPanel && (!frame.value?.contains(document.activeElement) || !canFocus(document.activeElement))) focusPage()
  lastScrollTop = scroller.value.scrollTop
}, { flush: 'post' })

function sourceLocation(page = 'sources', params = {}) {
  return sourcesLocation(page, { kind: route.params.kind, ...params })
}

function parentLocation() {
  const { kind, pluginId, sourceId, workId } = route.params
  switch (screen.value) {
    case 'catalog':
    case 'settings':
    case 'plugin-management': return browseLocation(mediaKind.value)
    case 'catalog-search': return catalogLocation(kind, pluginId)
    case 'sources': return kind ? browseLocation(kind) : pluginManagementLocation()
    case 'source-add':
    case 'source-catalog':
    case 'source-settings': return sourceLocation()
    case 'plugin': return sourceId ? (source.value ? sourceLocation('source-catalog', { sourceId }) : sourceLocation()) : browseLocation(kind)
    case 'about': return { name: 'settings' }
    case 'work': return originLocation(route)
    case 'reader': return ['updates', 'chapters'].includes(route.meta.origin) ? originLocation(route)
      : workLocation(route.meta.origin, workById(workId))
    default: return null
  }
}

function goBack() {
  if (activePopup.value) { closePopup(); return }
  if (sheet.value) { closeSheet(); return }
  const parent = parentLocation()
  if (!parent) return
  const parentPath = router.resolve(parent).path
  const { back, returnToWork } = router.options.history.state
  const previous = back ? router.resolve(back) : null
  if (previous) {
    const fromScreen = previous.meta.screen
    const { pluginId, sourceId, workId } = route.params
    const fromPrimary = ['settings', 'plugin-management'].includes(screen.value) && previous.meta.primary
    const fromPlugin = screen.value === 'catalog' && fromScreen === 'plugin' && previous.params.pluginId === pluginId
    const fromManagement = screen.value === 'plugin' && sourceId && fromScreen === 'plugin-management'
    const fromSource = screen.value === 'source-settings' && fromScreen === 'source-catalog' && previous.params.sourceId === sourceId
    const fromAddShortcut = ['source-add', 'source-catalog'].includes(screen.value) && ['browse', 'plugin-management'].includes(fromScreen)
    const fromList = screen.value === 'reader' && previous.path === router.resolve(originLocation(route)).path
    const fromWork = screen.value === 'reader' && fromScreen === 'work' && previous.meta.origin === route.meta.origin && previous.params.workId === workId
    const fromRecovery = fromScreen === 'work' && returnToWork === back
    if (previous.path === parentPath || fromPrimary || fromPlugin || fromManagement || fromSource || fromAddShortcut || fromList || fromWork || fromRecovery) {
      router.back()
      return
    }
  }
  replacingBackPath = parentPath
  router.replace(parent)
}

function popupQuery() {
  const { types: _types, menu: _menu, ...query } = route.query
  return query
}

function openPopup(popup) {
  if (activePopup.value === popup) { closePopup(); return }
  const target = { path: route.path, query: { ...popupQuery(), ...(popup === 'type' ? { types: '1' } : { menu: 'more' }) } }
  if (activePopup.value) router.replace(target)
  else router.push(target)
}

function closePopup(kind = activeKind.value.id) {
  if (!activePopup.value || popupClosing) return
  popupClosing = true
  const location = kind === activeKind.value.id ? { path: route.path }
    : destinationLocation(currentDestination.value.id, kind, screen.value)
  const target = { ...location, query: popupQuery() }
  if (router.options.history.state.back === router.resolve(target).fullPath) router.back()
  else router.replace(target).finally(() => { popupClosing = false })
}

function dismissPopup(event) {
  if (!activePopup.value) return
  event.preventDefault()
  closePopup()
}

function primaryLocation(id) {
  return destinationLocation(id, activeKind.value.id, id === currentDestination.value.id ? screen.value : undefined)
}

function selectPrimary(event, navigate, id) {
  if (activePopup.value && id === currentDestination.value.id && !event.metaKey && !event.ctrlKey &&
    !event.shiftKey && !event.altKey && event.button === 0) {
    event.preventDefault()
    closePopup()
  } else navigate(event)
}

function check(id) {
  if (checkSources(id)) notify('示例源检查已完成')
}

function checkVersions() {
  if (checkPluginVersions()) notify('已检查示例插件版本，未更改安装记录')
}
</script>

<template>
  <div ref="frame" class="app-shell" :class="{ 'has-capsule': currentDestination }"
    :data-theme="resolvedTheme" :data-screen="screen" @click.capture="rememberActivation" @keydown.esc="dismissPopup">
    <header v-if="showHeader" class="app-bar" :inert="Boolean(activePopup)">
      <div class="app-bar-inner">
        <button v-if="!currentDestination" class="icon-button back-button" type="button" aria-label="返回" @click="goBack"><AppIcon name="back" /></button>
        <div class="app-bar-title-group">
          <div class="app-bar-identity">
            <h1 ref="pageTitle" class="app-bar-title" tabindex="-1" :title="title">{{ title }}</h1>
            <span v-if="currentDestination" class="subtle">{{ activeKind.label }}</span>
            <span v-else-if="screen === 'catalog' && installations[plugin.id]" class="subtle">v{{ installations[plugin.id] }}</span>
          </div>
        </div>
        <div class="bar-actions">
          <button v-if="screen === 'history' && hasKindHistory" class="icon-button" type="button"
            :aria-label="`清空${activeKind.label}历史`" aria-haspopup="dialog" title="清空当前类型历史" @click="openSheet('clear-history')"><AppIcon name="delete" /></button>
          <button v-else-if="screen === 'updates'" class="source-button" type="button" :disabled="!hasKindFavorites"
            :aria-disabled="checkingWorkUpdates.has(activeKind.id) || undefined" :aria-label="`模拟检查已收藏的${activeKind.label}`" @click="checkWorkUpdates(activeKind.id)">
            <AppIcon name="refresh" /><span>模拟检查</span>
          </button>
          <button v-else-if="screen === 'plugin-management'" class="source-button" type="button" :disabled="!canCheckPluginVersions"
            aria-label="检查版本（已安装插件，本地示例）" @click="checkVersions"><AppIcon name="refresh" /><span>检查版本</span></button>
          <template v-else-if="screen === 'sources'">
            <button class="icon-button" type="button" aria-label="检查已启用插件源" :disabled="!sources.some(({ enabled }) => enabled)" @click="check()">
              <AppIcon name="refresh" />
            </button>
            <RouterLink class="icon-button" :to="sourceLocation('source-add')" aria-label="添加插件源" data-return-focus="add-source"><AppIcon name="add" /></RouterLink>
          </template>
          <template v-else-if="screen === 'source-catalog' && source">
            <button class="icon-button" type="button" aria-label="检查此插件源" :disabled="!source.enabled" @click="check(source.id)"><AppIcon name="refresh" /></button>
            <RouterLink class="icon-button" :to="sourceLocation('source-settings', { sourceId: source.id })" aria-label="来源设置" data-return-focus="source-settings">
              <AppIcon name="settings" />
            </RouterLink>
          </template>
          <template v-else-if="catalogScreen && isAvailable(plugin)">
            <button v-if="screen === 'catalog'" class="icon-button" type="button" aria-label="目录显示设置" aria-haspopup="dialog" @click="openSheet('display')"><AppIcon name="settings" /></button>
            <button v-if="plugin.catalogAction" class="icon-button" type="button" aria-label="插件操作" aria-haspopup="dialog" @click="openSheet('actions')"><AppIcon name="more" /></button>
          </template>
          <button v-else-if="screen === 'work'" class="icon-button" type="button" aria-label="详情显示设置" aria-haspopup="dialog" @click="openSheet('work-display')"><AppIcon name="settings" /></button>
        </div>
      </div>
    </header>

    <div class="page-stage" :inert="Boolean(activePopup)">
      <RouterView v-slot="{ Component, route: viewRoute }">
        <Transition name="page" @before-enter="orientPage" @before-leave="retirePage">
          <main :key="viewRoute.path" ref="scroller" class="app-content" tabindex="-1"
            :data-screen="viewRoute.meta.screen" :data-primary="viewRoute.meta.primary" @scroll.passive="trackPrimaryScroll">
            <div class="page-body" :class="{ 'edge-page': ['reader', 'work'].includes(viewRoute.meta.screen) }">
              <component :is="Component" />
            </div>
          </main>
        </Transition>
      </RouterView>
    </div>

    <div v-if="activePopup" class="nav-dismiss" aria-hidden="true" @click="closePopup()"></div>
    <Transition name="capsule" @before-leave="retireCapsule">
      <div v-if="currentDestination" ref="capsule" class="capsule-layer" :data-hidden="dockHidden" @focusin="revealDock">
        <nav class="app-nav" aria-label="主导航" :style="{ '--nav-count': navigation.items.length }">
          <div class="nav-slots">
            <div class="nav-items" :style="{ '--nav-index': activeIndex }">
              <span class="nav-selection" aria-hidden="true"></span>
              <RouterLink v-for="destination in navigation.items" :key="destination.id" :to="primaryLocation(destination.id)"
                :replace="Boolean(activePopup)" custom v-slot="{ href, navigate }">
                <a :href="href" class="nav-control" :aria-label="destination.label" :title="destination.label"
                  :aria-current="destination.id === currentDestination.id ? 'page' : undefined"
                  :data-return-focus="`nav-${destination.id}`" @click="selectPrimary($event, navigate, destination.id)">
                  <AppIcon :name="destination.icon" /><span>{{ destination.label }}</span>
                </a>
              </RouterLink>
            </div>
          </div>

          <span class="nav-divider" aria-hidden="true"></span>

          <button class="nav-control nav-edge" type="button" aria-label="更多" title="更多"
            aria-controls="more-options" :aria-expanded="activePopup === 'more'"
            data-return-focus="more-trigger" @click="openPopup('more')">
            <AppIcon name="more" /><span>更多</span>
          </button>
          <Transition name="nav-flyout">
            <div id="more-options" v-show="activePopup === 'more'" class="nav-popup nav-popup-more" :inert="activePopup !== 'more'"
              role="group" aria-label="更多选项">
              <RouterLink class="nav-option" :to="{ name: 'settings' }" replace>
                <span class="nav-option-icon"><AppIcon name="settings" /></span><span>设置</span>
              </RouterLink>
              <RouterLink class="nav-option" :to="pluginManagementLocation()" replace>
                <span class="nav-option-icon"><AppIcon name="link" /></span><span>插件管理</span>
              </RouterLink>
            </div>
          </Transition>

          <button class="nav-control nav-edge" type="button" :aria-label="`切换媒体类型，当前为${activeKind.label}`"
            :title="`媒体类型：${activeKind.label}`" aria-controls="media-types" :aria-expanded="activePopup === 'type'"
            data-return-focus="type-trigger" @click="openPopup('type')">
            <AppIcon :name="activeKind.icon" /><span>{{ activeKind.label }}</span>
          </button>
          <Transition name="nav-flyout">
            <div id="media-types" v-show="activePopup === 'type'" class="nav-popup" :inert="activePopup !== 'type'"
              role="group" aria-label="选择媒体类型">
              <button v-for="kind in kinds" :key="kind.id" class="nav-option" type="button"
                :aria-current="kind.id === activeKind.id ? 'true' : undefined" @click="closePopup(kind.id)">
                <span class="nav-option-icon"><AppIcon :name="kind.icon" /></span><span>{{ kind.label }}</span>
                <AppIcon v-if="kind.id === activeKind.id" name="check" class="nav-check" />
              </button>
            </div>
          </Transition>
        </nav>
      </div>
    </Transition>

    <div class="status-area" role="status"><p v-if="notice" :key="noticeId">{{ notice }}</p></div>
  </div>
</template>
