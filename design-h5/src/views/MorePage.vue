<script setup>
import { useRoute } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import { usePreview } from '../prototype.js'

const route = useRoute()
const { theme } = usePreview()
const themeModes = [
  { id: 'system', label: '跟随系统' },
  { id: 'light', label: '浅色' },
  { id: 'dark', label: '深色' },
]
</script>

<template>
  <template v-if="route.meta.screen === 'settings'">
    <fieldset class="theme-options">
      <legend>主题模式</legend>
      <label v-for="mode in themeModes" :key="mode.id" class="theme-option">
        <span>{{ mode.label }}</span>
        <input v-model="theme" type="radio" name="theme" :value="mode.id" />
      </label>
    </fieldset>
    <RouterLink class="menu-card settings-about" :to="{ name: 'about' }" data-return-focus="about">
      <AppIcon name="info" /><span class="row-copy"><strong>关于</strong></span><AppIcon class="arrow-icon" name="chevron" />
    </RouterLink>
  </template>

  <section v-else class="about-panel">
    <h2 class="about-wordmark">evilo</h2>
    <p class="subtle">H5 交互原型 · 本地示例数据</p>
  </section>
</template>
