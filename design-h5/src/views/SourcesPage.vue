<script setup>
import { computed, nextTick, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import ChoiceGroup from '../components/ChoiceGroup.vue'
import EmptyState from '../components/EmptyState.vue'
import PluginRow from '../components/PluginRow.vue'
import SearchField from '../components/SearchField.vue'
import Sheet from '../components/Sheet.vue'
import { pluginManagementLocation, sourcePluginLocation, sourcesLocation } from '../locations.js'
import { kindById, plugins } from '../mock-data.js'
import { usePreview } from '../prototype.js'
import { usePageSheet } from '../usePageSheet.js'

const route = useRoute()
const router = useRouter()
const { sources, sourceFor, sourceList, installations, pendingVersion, addSource, setSourceEnabled,
  removeSource, checkSources, notify, goBack, focusPage } = usePreview()
const { sheet, openSheet, closeSheet } = usePageSheet()
const { screen } = route.meta
const { sourceId, kind: kindId } = route.params
const source = computed(() => sourceFor(sourceId))
const list = computed(() => source.value && sourceList(source.value.id))
const listFilters = [{ id: 'all', label: '全部插件' }, { id: 'installed', label: '已安装' }]
const managementViews = [
  { id: 'installed', label: '已安装' },
  { id: 'updates', label: '待更新版本' },
  { id: 'available', label: '可安装插件' },
]
const managementView = computed({
  get: () => managementViews.find(({ id }) => id === route.query.view)?.id ?? 'installed',
  set: (view) => router.replace(pluginManagementLocation(view)),
})
const managementPlugins = computed(() => plugins.filter((plugin) => {
  if (managementView.value === 'updates') return pendingVersion(plugin)
  if (managementView.value === 'available') return !installations[plugin.id] && sourceFor(plugin.source)?.enabled
  return installations[plugin.id]
}))
const dateTime = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const name = ref('')
const address = ref('')
const allowHttp = ref(false)
const formError = ref('')
const checkedAt = computed(() => source.value?.checkedAt ? dateTime.format(source.value.checkedAt) : '尚未检查')

function location(page = 'sources', id) {
  return sourcesLocation(page, { kind: kindId, ...(id ? { sourceId: id } : {}) })
}

function sourcePlugins(id) {
  return plugins.filter((plugin) => plugin.source === id)
}

const sourceRows = computed(() => sources.value.map((item) => {
  const entries = sourcePlugins(item.id)
  return { item, host: new URL(item.url).host, count: entries.length, installed: entries.filter((plugin) => installations[plugin.id]).length }
}))
const availablePlugins = computed(() => source.value ? sourcePlugins(source.value.id) : [])

function matches(plugin, query) {
  return `${plugin.name} ${plugin.publisher} ${plugin.kinds.map((id) => kindById(id).label).join(' ')}`
    .toLocaleLowerCase('zh-CN').includes(query.trim().toLocaleLowerCase('zh-CN'))
}

const filteredSource = computed(() => list.value ? availablePlugins.value.filter((plugin) =>
  (list.value.filter !== 'installed' || installations[plugin.id]) && matches(plugin, list.value.query)) : [])

function caption(plugin) {
  const labels = plugin.kinds.map((id) => kindById(id).label)
  const version = installations[plugin.id]
  if (version) labels.push(`v${version}`)
  return labels.join(' · ')
}

function status(plugin) {
  const target = pendingVersion(plugin)
  return target ? `可更新至 v${target}` : undefined
}

function managementCaption(plugin) {
  const origin = sourceFor(plugin.source)
  return [origin?.name, caption(plugin), origin && !origin.enabled ? '来源已停用' : ''].filter(Boolean).join(' · ')
}

function managementTarget(plugin) {
  const version = managementView.value === 'updates' ? pendingVersion(plugin) : undefined
  return sourcePluginLocation(plugin, { version })
}

async function showAvailable() {
  await router.replace(pluginManagementLocation('available'))
  nextTick(() => focusPage())
}

function resetSourceList() {
  list.value.query = ''
  list.value.filter = 'all'
  nextTick(() => focusPage())
}

async function subscribe() {
  const result = addSource(name.value, address.value, allowHttp.value)
  formError.value = result.error ?? ''
  if (result.error) return
  await router.replace(location('source-catalog', result.id))
  notify('已添加示例源')
}

async function confirmRemoval() {
  removeSource(source.value.id)
  await router.replace(location())
  notify('已移除插件源')
}
</script>

<template>
  <template v-if="screen === 'plugin-management'">
    <RouterLink class="menu-card" :to="location()" data-return-focus="sources">
      <AppIcon name="link" />
      <span class="row-copy"><strong>插件源</strong><span>{{ sources.filter(({ enabled }) => enabled).length }} 个已启用</span></span>
      <AppIcon class="arrow-icon" name="chevron" />
    </RouterLink>
    <ChoiceGroup v-model="managementView" :choices="managementViews" title="筛选插件管理列表" hide-title />
    <ul v-if="managementPlugins.length" class="plugin-grid">
      <PluginRow v-for="plugin in managementPlugins" :key="plugin.id" :plugin="plugin"
        :to="managementTarget(plugin)" :installed="Boolean(installations[plugin.id])" :caption="managementCaption(plugin)"
        :status="managementView === 'updates' ? status(plugin) : undefined" />
    </ul>
    <EmptyState v-else-if="managementView === 'updates'" icon="refresh" title="没有已发现的插件版本更新"
      description="检查版本仅查询启用的示例源，不会安装插件。" />
    <EmptyState v-else icon="browse" :title="managementView === 'available' ? '没有可安装插件' : '还没有安装插件'"
      :description="managementView === 'available' && sources.length ? '这里只显示已启用的示例源中尚未安装的插件。' : undefined">
      <RouterLink v-if="!sources.length" class="button outline" :to="location('source-add')" data-return-focus="add-source">添加插件源</RouterLink>
      <button v-else-if="managementView === 'installed'" type="button" class="button outline" @click="showAvailable">查看可安装插件</button>
    </EmptyState>
  </template>

  <template v-else-if="screen === 'sources'">
    <ul v-if="sourceRows.length" class="source-list">
      <li v-for="{ item, host, count, installed } in sourceRows" :key="item.id" class="source-card">
        <RouterLink class="source-card-main" :to="location('source-catalog', item.id)" :data-return-focus="`source-${item.id}`">
          <span class="entry-icon" aria-hidden="true"><AppIcon name="link" /></span>
          <span class="row-copy">
            <strong>{{ item.name }}</strong>
            <span>{{ host }}</span>
            <span>{{ count }} 个插件 · {{ installed }} 个已安装</span>
          </span>
        </RouterLink>
        <label class="switch-control">
          <input type="checkbox" role="switch" :checked="item.enabled" :aria-label="`启用${item.name}`"
            @change="setSourceEnabled(item, $event.target.checked)" />
          <span class="switch-track" aria-hidden="true"></span>
        </label>
        <RouterLink class="icon-button" :to="location('source-settings', item.id)" :aria-label="`${item.name}设置`"
          :data-return-focus="`source-settings-${item.id}`"><AppIcon name="settings" /></RouterLink>
      </li>
    </ul>
    <EmptyState v-else icon="link" title="还没有插件源">
      <RouterLink class="button outline" :to="location('source-add', null)">添加插件源</RouterLink>
    </EmptyState>
  </template>

  <form v-else-if="screen === 'source-add'" class="form-card" @submit.prevent="subscribe">
    <label class="field-label"><span>名称 <span class="subtle">（选填）</span></span>
      <input v-model="name" autocomplete="off" maxlength="48" />
    </label>
    <label class="field-label">插件源地址
      <input v-model="address" type="url" inputmode="url" required autocomplete="off" autocapitalize="none" spellcheck="false"
        placeholder="https://example.org/plugins.json" :aria-invalid="Boolean(formError)" @input="formError = ''" />
    </label>
    <label class="check-row"><input v-model="allowHttp" type="checkbox" />允许 HTTP</label>
    <p v-if="allowHttp" class="field-warning">HTTP 不加密。实际订阅时应优先使用 HTTPS。</p>
    <p v-if="formError" class="field-warning" role="alert">{{ formError }}</p>
    <div class="form-actions"><button class="button primary" type="submit">添加示例源</button></div>
  </form>

  <template v-else-if="source && screen === 'source-catalog'">
    <div v-if="!source.enabled" class="inline-state"><AppIcon name="info" />来源已停用，不能安装、更新或浏览作品。</div>
    <SearchField v-model="list.query" label="搜索此来源的插件" />
    <ChoiceGroup v-model="list.filter" :choices="listFilters" title="筛选插件" hide-title />
    <ul v-if="filteredSource.length" class="plugin-grid">
      <PluginRow v-for="plugin in filteredSource" :key="plugin.id" :plugin="plugin"
        :to="sourcePluginLocation(plugin, { kind: kindId })" :installed="Boolean(installations[plugin.id])"
        :caption="caption(plugin)" :status="status(plugin)" />
    </ul>
    <EmptyState v-else-if="availablePlugins.length" icon="search" title="没有符合条件的插件">
      <button type="button" class="button outline" @click="resetSourceList">查看全部插件</button>
    </EmptyState>
    <EmptyState v-else icon="browse" title="此来源暂无插件" />
  </template>

  <template v-else-if="source && screen === 'source-settings'">
    <section class="form-card" aria-label="来源设置">
      <label class="setting-line">
        <span class="row-copy"><strong>启用插件源</strong><span>{{ source.name }}</span></span>
        <span class="switch-control">
          <input type="checkbox" role="switch" :aria-label="`启用${source.name}`" :checked="source.enabled" @change="setSourceEnabled(source, $event.target.checked)" />
          <span class="switch-track" aria-hidden="true"></span>
        </span>
      </label>
      <label class="field-label">插件源地址<input :value="source.url" readonly @focus="$event.target.select()" /></label>
      <div class="setting-line">
        <span class="row-copy"><strong>上次示例检查</strong><span>{{ checkedAt }}</span></span>
        <button type="button" class="button outline" :disabled="!source.enabled"
          @click="checkSources(source.id); notify('示例检查已完成')"><AppIcon name="refresh" />检查</button>
      </div>
      <div class="form-actions">
        <button class="button outline danger" type="button" aria-haspopup="dialog" @click="openSheet('remove-source')"><AppIcon name="delete" />移除插件源</button>
      </div>
    </section>
    <Sheet v-if="sheet === 'remove-source'" title="移除插件源" @dismiss="closeSheet">
      <p class="sheet-copy">移除「{{ source.name }}」及其安装记录？收藏和阅读进度会保留。</p>
      <div class="form-actions"><button type="button" class="button outline" data-sheet-focus @click="closeSheet">取消</button>
        <button type="button" class="button danger-fill" @click="confirmRemoval">移除</button></div>
    </Sheet>
  </template>

  <EmptyState v-else icon="link" title="这个插件源已不存在">
    <button type="button" class="button outline" @click="goBack">返回</button>
  </EmptyState>
</template>
