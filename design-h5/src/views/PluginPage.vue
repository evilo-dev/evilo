<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import Sheet from '../components/Sheet.vue'
import { catalogLocation } from '../locations.js'
import { kindById, pluginById } from '../mock-data.js'
import { usePreview } from '../prototype.js'
import { usePageSheet } from '../usePageSheet.js'

const route = useRoute()
const router = useRouter()
const { browseKind, sourceFor, installations, pendingVersion, install, uninstall, notify } = usePreview()
const { sheet, openSheet, closeSheet } = usePageSheet()
const plugin = pluginById(route.params.pluginId)
const source = computed(() => sourceFor(plugin.source))
const installed = computed(() => installations[plugin.id])
const latest = plugin.releases[0]
const version = ref(plugin.releases.includes(route.query.version) ? route.query.version : latest)
const approved = ref(false)
const preferredKind = route.name === 'browse-plugin' ? route.params.kind : browseKind.value
const kind = plugin.kinds.includes(preferredKind) ? preferredKind : plugin.kinds[0]
const catalog = catalogLocation(kind, plugin.id)
const canChangeVersion = computed(() => source.value?.enabled && version.value !== installed.value)
const releaseAction = computed(() => !installed.value ? '安装' : version.value === latest ? '更新' : '切换版本')

watch(sheet, () => { approved.value = false })
watch(() => route.query.version, (release) => {
  if (plugin.releases.includes(release)) version.value = release
})

async function confirmInstall(open = false) {
  if (!canChangeVersion.value || (plugin.thirdParty && !approved.value)) return
  const release = version.value
  if (!install(plugin, release)) return
  if (open) await router.replace(catalog)
  else closeSheet()
  notify(`已记录示例安装 · v${release}`)
}

function confirmUninstall() {
  uninstall(plugin)
  version.value = latest
  closeSheet()
  notify('已卸载示例插件')
}
</script>

<template>
  <div class="plugin-detail">
    <section class="detail-card plugin-identity" aria-label="插件信息">
      <span class="plugin-mark large-mark" :data-tone="plugin.tone" aria-hidden="true">{{ plugin.mark }}</span>
      <div class="row-copy">
        <span>发布者：{{ plugin.publisher }}</span>
        <div class="tag-row">
          <span v-for="id in plugin.kinds" :key="id" class="plugin-badge"><AppIcon :name="kindById(id).icon" />{{ kindById(id).label }}</span>
          <span v-if="installed" class="plugin-badge installed-badge">已安装</span>
          <span v-if="route.name !== 'browse-plugin' && pendingVersion(plugin)" class="plugin-badge">可更新至 v{{ pendingVersion(plugin) }}</span>
        </div>
        <p>{{ plugin.description }}</p>
      </div>
    </section>

    <dl class="detail-card detail-facts">
      <div><dt>插件源</dt><dd>{{ source?.name ?? '已移除' }}</dd></div>
      <div v-if="source"><dt>地址</dt><dd>{{ source.url }}</dd></div>
      <div><dt>已安装版本</dt><dd>{{ installed ? `v${installed}` : '未安装' }}</dd></div>
    </dl>
    <div v-if="!source?.enabled" class="inline-state"><AppIcon name="info" />{{ source ? '插件源已停用' : '插件源已移除' }}，无法安装或浏览。</div>

    <fieldset class="release-list">
      <legend class="list-label">可用版本</legend>
      <label v-for="release in plugin.releases" :key="release" class="release-row" :class="{ 'is-selected': release === version }">
        <input v-model="version" type="radio" name="plugin-release" :value="release" />
        <strong>v{{ release }}</strong>
        <span class="tag-row">
          <span v-if="release === latest" class="plugin-badge">最新</span>
          <span v-if="release === installed" class="plugin-badge installed-badge">当前安装</span>
        </span>
      </label>
    </fieldset>
  </div>

  <div class="plugin-detail-actions">
    <button v-if="installed" type="button" class="button outline danger" aria-haspopup="dialog" @click="openSheet('uninstall')">卸载</button>
    <button v-if="canChangeVersion" type="button" class="button" :class="installed ? 'outline' : 'primary'"
      aria-haspopup="dialog" @click="openSheet('install')">{{ releaseAction }}</button>
    <RouterLink v-if="installed && source?.enabled" class="button primary" :to="catalog" data-return-focus="open-plugin">浏览</RouterLink>
  </div>

  <Sheet v-if="sheet === 'install' && canChangeVersion" :title="`确认${releaseAction}`" @dismiss="closeSheet">
    <dl class="detail-facts review-facts">
      <div><dt>插件</dt><dd>{{ plugin.name }} · v{{ version }}</dd></div>
      <div><dt>发布者</dt><dd>{{ plugin.publisher }}</dd></div>
      <div><dt>插件源</dt><dd>{{ source.url }}</dd></div>
    </dl>
    <p class="sheet-copy">仅更改原型里的安装记录，不下载或运行插件。</p>
    <label v-if="plugin.thirdParty" class="check-row"><input v-model="approved" type="checkbox" />同意模拟安装这个第三方插件</label>
    <div class="form-actions">
      <button type="button" class="button outline" data-sheet-focus @click="closeSheet">取消</button>
      <button v-if="!installed" type="button" class="button outline" :disabled="plugin.thirdParty && !approved" @click="confirmInstall(true)">安装并浏览</button>
      <button type="button" class="button primary" :disabled="plugin.thirdParty && !approved" @click="confirmInstall()">{{ releaseAction }}</button>
    </div>
  </Sheet>

  <Sheet v-else-if="sheet === 'uninstall' && installed" title="卸载插件" @dismiss="closeSheet">
    <p class="sheet-copy">卸载「{{ plugin.name }}」v{{ installed }}？收藏和阅读进度会保留。</p>
    <div class="form-actions"><button type="button" class="button outline" data-sheet-focus @click="closeSheet">取消</button>
      <button type="button" class="button danger-fill" @click="confirmUninstall">卸载</button></div>
  </Sheet>
</template>
