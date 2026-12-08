<script setup>
import { computed, nextTick } from 'vue'
import { useRoute } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import EmptyState from '../components/EmptyState.vue'
import PluginRow from '../components/PluginRow.vue'
import SearchField from '../components/SearchField.vue'
import { browsePluginLocation, catalogLocation, pluginManagementLocation, sourcesLocation } from '../locations.js'
import { kindById, plugins } from '../mock-data.js'
import { usePreview } from '../prototype.js'

const route = useRoute()
const { browseQueries, browseSources, installations, isAvailable, sourceFor, sources, focusPage } = usePreview()
const kind = kindById(route.params.kind)
const browseSource = computed({
  get: () => browseSources[kind.id] ?? 'all',
  set: (sourceId) => { browseSources[kind.id] = sourceId },
})
const enabledSources = computed(() => sources.value.filter(({ enabled }) => enabled))
const selectableSources = computed(() => sources.value.filter(({ id, enabled }) => enabled || id === browseSource.value))
const forKind = plugins.filter((plugin) => plugin.kinds.includes(kind.id))
const installed = computed(() => forKind.filter(isAvailable))
const emptyTitle = computed(() => {
  if (!sources.value.length) return '还没有插件源'
  if (forKind.some((plugin) => installations[plugin.id])) return `已安装的${kind.label}插件来源已停用`
  return `还没有安装${kind.label}插件`
})
const matching = computed(() => {
  const query = browseQueries[kind.id].trim().toLocaleLowerCase('zh-CN')
  return installed.value.filter((plugin) => (browseSource.value === 'all' || plugin.source === browseSource.value) &&
    `${plugin.name} ${plugin.publisher} ${sourceFor(plugin.source)?.name}`.toLocaleLowerCase('zh-CN').includes(query))
})

function resetFilters() {
  browseQueries[kind.id] = ''
  browseSource.value = 'all'
  nextTick(() => focusPage())
}
</script>

<template>
  <div class="list-toolbar">
    <SearchField v-model="browseQueries[kind.id]" label="搜索已安装插件" />
    <label v-if="selectableSources.length" class="select-pill">
      <AppIcon name="link" />
      <select v-model="browseSource" aria-label="按插件源筛选">
        <option value="all">全部来源</option>
        <option v-for="source in selectableSources" :key="source.id" :value="source.id">
          {{ source.name }}{{ source.enabled ? '' : '（已停用）' }}
        </option>
      </select>
    </label>
  </div>

  <section class="plugin-list-section" aria-label="已安装插件">
    <template v-if="matching.length">
      <h2 class="list-label">已安装插件</h2>
      <ul class="plugin-grid">
        <PluginRow v-for="plugin in matching" :key="plugin.id" :plugin="plugin" installed
          :to="catalogLocation(kind.id, plugin.id)" :details="browsePluginLocation(kind.id, plugin.id)"
          :caption="`${sourceFor(plugin.source).name} · v${installations[plugin.id]}`" />
      </ul>
    </template>
    <EmptyState v-else-if="installed.length" icon="search" title="没有匹配的插件">
      <button type="button" class="button outline" @click="resetFilters">清除筛选</button>
    </EmptyState>
    <EmptyState v-else icon="browse" :title="emptyTitle">
      <div class="empty-actions">
        <RouterLink v-if="enabledSources.length" class="button primary" :to="pluginManagementLocation('available')"
          data-return-focus="available-plugins">查看可安装插件</RouterLink>
        <RouterLink class="button outline" :to="sourcesLocation('source-add')" data-return-focus="add-source">添加插件源</RouterLink>
      </div>
    </EmptyState>
  </section>
</template>
