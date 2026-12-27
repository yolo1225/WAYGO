<script setup lang="ts">
import type { Trip } from '../api/types'
import TripCard from './TripCard.vue'
defineProps<{ detail?: boolean }>()
const placeholder: Trip = { tripId: 'loading', origin: { text: '出发地点' }, destination: { text: '目的地点' }, departureStart: '2000-01-01T12:00:00+08:00', departureEnd: '2000-01-01T13:00:00+08:00', travelMode: 'TAXI', remainingSeats: 2, owner: { userId: 'loading', nickname: '同行者', school: '学校资料' } }
</script>

<template>
  <div
    class="trip-loading"
    :class="detail ? 'detail-grid' : 'trip-list'"
    aria-busy="true"
    aria-hidden="true"
    inert
  >
    <template v-if="detail">
      <div class="detail-main">
        <article class="surface">
          <h2>行程路线与安排</h2><TripCard :trip="placeholder" /><div class="fact-grid">
            <p>出发安排</p><p>费用说明</p><p>到达时间</p>
          </div>
        </article>
        <article class="surface">
          <h2>发布者</h2><p>同行公开资料</p>
        </article>
        <article class="surface">
          <h2>补充说明</h2><p>行程备注与同行安排</p>
        </article>
      </div>
      <aside class="detail-aside">
        <article class="surface">
          <h2>同行名额</h2><p>正在加载同行信息</p><button
            class="button primary wide"
            tabindex="-1"
          >
            申请加入
          </button>
        </article>
      </aside>
    </template>
    <TripCard
      v-for="index in detail ? 0 : 3"
      v-else
      :key="index"
      :trip="placeholder"
    />
  </div>
</template>

<style scoped>
.trip-loading[aria-busy=true] { --loading-fill: #e3e7ec; pointer-events: none; }
.trip-loading[aria-busy=true] :deep(:is(h2, p, small, b, strong, .card-top > span, .host-name, .host-school, .avatar, .badge, .seat-count, .button)) { color: transparent; user-select: none; border-color: transparent; border-radius: 6px; background: var(--loading-fill); }
.trip-loading[aria-busy=true] :deep(.van-icon) { visibility: hidden; }
.trip-loading[aria-busy=true] :deep(.card-top > span) { min-inline-size: 6ch; }
.trip-loading[aria-busy=true] :deep(.route-labels b) { min-inline-size: 12ch; }
.trip-loading[aria-busy=true] p { min-block-size: 1lh; }
@media (forced-colors: active) {
  .trip-loading[aria-busy=true] { --loading-fill: GrayText; }
  .trip-loading[aria-busy=true] :deep(:is(h2, p, small, b, strong, span, .button)) { forced-color-adjust: none; }
}
</style>
