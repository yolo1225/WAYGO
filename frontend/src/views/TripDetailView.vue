<script setup>
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { apiClient } from '../api/client'

const route = useRoute()
const trip = ref(null)
const error = ref('')

onMounted(async () => {
  try {
    const response = await apiClient.get(`/trips/${encodeURIComponent(String(route.params.id))}`)
    trip.value = response.data
  } catch (reason) {
    const response = reason?.response
    error.value = response?.data?.code === 'NOT_FOUND' ? '这条行程当前不可见或已不存在。' : '暂时无法载入行程。'
  }
})
</script>

<template>
  <section class="workspace-page">
    <article v-if="trip" class="panel detail-panel"><p class="eyebrow">TRIP DETAIL</p><h1>行程详情</h1><pre>{{ JSON.stringify(trip, null, 2) }}</pre></article>
    <p v-else-if="error" class="form-error" role="alert">{{ error }}</p>
    <p v-else role="status">正在载入行程…</p>
  </section>
</template>
