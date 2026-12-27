<script setup lang="ts">
defineProps<{ notification?: boolean }>()
</script>
<template>
  <div
    class="collection-loading form-stack"
    aria-busy="true"
    aria-hidden="true"
    inert
  >
    <article
      v-for="index in 3"
      :key="index"
      class="surface"
      :class="{ notification }"
    >
      <span
        v-if="notification"
        class="symbol"
      >通知</span>
      <div class="loading-copy">
        <div class="card-top">
          <b>同行行程与申请</b><span
            v-if="!notification"
            class="badge"
          >进行中</span>
        </div>
        <div class="application-route">
          <b>出发地点 → 目的地点</b><small>出行安排与状态</small>
        </div>
        <div
          v-if="!notification"
          class="action-row"
        >
          <button class="button outline">
            查看详情
          </button>
        </div>
      </div>
    </article>
  </div>
</template>
<style scoped>
.collection-loading[aria-busy=true] { --loading-fill: color-mix(in oklab, var(--waygo-surface, white), var(--waygo-muted) 15%); }
.loading-copy { flex: 1; min-width: 0; }
.collection-loading[aria-busy=true] :is(b, small, .badge, .symbol, button) { color: transparent; background: var(--loading-fill); border-color: transparent; border-radius: 6px; user-select: none; }
.collection-loading[aria-busy=true] small { display: block; width: 55%; min-height: 1lh; margin-top: 8px; }
@media (forced-colors: active) {
  .collection-loading[aria-busy=true] { --loading-fill: GrayText; }
  .collection-loading[aria-busy=true] :is(b, small, .badge, .symbol, button) { forced-color-adjust: none; }
}
</style>
