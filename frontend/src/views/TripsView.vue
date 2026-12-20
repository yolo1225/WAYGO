<script setup>
import { onMounted, ref } from 'vue'
import { apiClient } from '../api/client'

const loading = ref(true)
const error = ref('')
const trips = ref([])

onMounted(async () => {
  try {
    const response = await apiClient.get('/trips')
    trips.value = response.data.items
  } catch {
    error.value = '暂时无法载入行程。'
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="trips-page">
    <section class="hero">
      <p class="eyebrow">WAYGO · 同行出发</p>
      <h1>让每一次出发，<br /><em>都有人同行。</em></h1>
      <p>找到时间和方向相近的同行者，轻松完成出发前的安排。</p>
    </section>
    <section class="results" aria-live="polite">
      <div v-if="loading" class="empty"><p role="status">正在载入行程…</p></div>
      <div v-else-if="error" class="empty"><p class="form-error" role="alert">{{ error }}</p></div>
      <div v-else-if="trips.length === 0" class="empty">
        <h2>当前没有可申请的行程</h2>
        <p>新发布的同行计划会显示在这里。</p>
      </div>
      <div v-else class="trip-list">
        <RouterLink v-for="trip in trips" :key="trip.tripId" class="trip-card" :to="`/trips/${trip.tripId}`">
          <p class="eyebrow">{{ trip.owner.nickname }}</p>
          <h2>{{ trip.origin.text }} → {{ trip.destination.text }}</h2>
          <p>{{ trip.departureStart }} · 余 {{ trip.remainingSeats }} 席</p>
          <span class="card-action">查看行程</span>
        </RouterLink>
      </div>
    </section>
  </div>
</template>
