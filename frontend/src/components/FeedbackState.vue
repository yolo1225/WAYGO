<script setup lang="ts">
defineProps<{ loading?: boolean; error?: string; title?: string; description?: string }>()
defineEmits<{ retry: [] }>()
</script>

<template>
  <div
    class="feedback-state"
    :aria-busy="loading || undefined"
  >
    <template v-if="loading">
      <p role="status">
        正在载入，请稍候…
      </p>
      <div
        class="skeleton"
        aria-hidden="true"
      >
        <i /><i /><i />
      </div>
    </template>
    <template v-else-if="error">
      <span
        class="state-icon"
        aria-hidden="true"
      >!</span>
      <h2>暂时无法载入</h2><p role="alert">
        {{ error }}
      </p>
      <button
        class="button outline"
        @click="$emit('retry')"
      >
        重新尝试
      </button>
    </template>
    <template v-else>
      <div
        class="empty-path"
        aria-hidden="true"
      >
        <i /><b />
      </div>
      <h2>{{ title || '这里暂时没有记录' }}</h2><p>{{ description }}</p><slot />
    </template>
  </div>
</template>
