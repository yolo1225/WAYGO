<script setup lang="ts">
import { computed } from 'vue'
import type { Trip } from '../api/types'
import { dateLabel, timeLabel, travelModes, tripStatus } from '../api/types'

const props = defineProps<{ trip: Trip }>()
const statusText = computed(() => tripStatus(props.trip))
const statusClass = computed(() => {
  if (statusText.value === '招募中') return 'open'
  if (statusText.value === '已满员') return 'full'
  if (statusText.value === '已取消' || statusText.value === '已过期') return 'cancelled'
  return 'paused'
})
</script>

<template>
  <article class="trip-card">
    <div class="trip-card-main">
      <div class="card-top">
        <span>{{ dateLabel(trip.departureStart) }}</span><span class="mode-label"><van-icon
          name="logistics"
          aria-hidden="true"
        />{{ travelModes[trip.travelMode] || '同行' }}</span>
      </div>
      <div class="trip-route">
        <div
          class="route-dots"
          aria-hidden="true"
        >
          <i /><b />
        </div><div class="route-labels">
          <b>{{ trip.origin.text }}</b><b>{{ trip.destination.text }}</b>
        </div>
      </div>
      <div class="host-caption">
        <img
          v-if="trip.owner?.avatarUrl"
          class="avatar"
          :src="trip.owner.avatarUrl"
          alt=""
        ><span
          v-else
          class="avatar"
        >{{ trip.owner?.nickname?.slice(0, 1) || '同' }}</span><span class="host-name">{{ trip.owner?.nickname || '同行者' }}</span><span
          v-if="trip.owner?.school"
          class="muted host-school"
        >{{ trip.owner.school }} · 未核验</span>
      </div>
    </div>
    <div class="trip-card-time time">
      <small>出发时间</small><strong>{{ timeLabel(trip.departureStart) }}</strong><small>{{ trip.departureEnd === trip.departureStart ? '准时出发' : `最晚 ${timeLabel(trip.departureEnd)} 出发` }}</small>
    </div>
    <div class="trip-card-actions">
      <span
        class="badge"
        :class="statusClass"
      >{{ statusText }}</span><span class="seat-count">余 <b>{{ trip.remainingSeats }}</b> 个名额</span><RouterLink
        class="button outline"
        :to="`/trips/${trip.tripId}`"
        :aria-label="`查看${trip.origin.text}到${trip.destination.text}的行程`"
      >
        查看行程<van-icon
          name="arrow"
          aria-hidden="true"
        />
      </RouterLink>
    </div>
  </article>
</template>
