<script setup lang="ts">
import { usePageScroll } from '../composables/usePageScroll'
import { computed, onActivated, onDeactivated, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useCollection } from '../composables/useCollection'
import type { Trip } from '../api/types'
import FeedbackState from '../components/FeedbackState.vue'
import TripCard from '../components/TripCard.vue'
import SlidePanel from '../components/SlidePanel.vue'
import PlacePicker from '../components/PlacePicker.vue'
import TripLoading from '../components/TripLoading.vue'
usePageScroll()
const route = useRoute()
const router = useRouter()
const origin = ref(String(route.query.origin || ''))
const destination = ref(String(route.query.destination || ''))
const date = ref(String(route.query.date || ''))
const mode = ref(String(route.query.travelMode || ''))
const departureFrom = ref(String(route.query.departureFrom || ''))
const departureTo = ref(String(route.query.departureTo || ''))
const seats = ref(String(route.query.minSeats || '1'))
const validation = ref('')
const desktopFiltersOpen = ref(false)
const mobileFiltersOpen = ref(false)
const clock = ref(Date.now())
let dateTimer: ReturnType<typeof setInterval> | undefined
onActivated(() => { clock.value = Date.now(); dateTimer = setInterval(() => { clock.value = Date.now() }, 60000) })
onDeactivated(() => { clearInterval(dateTimer); mobileFiltersOpen.value = false; desktopFiltersOpen.value = false })
onBeforeUnmount(() => clearInterval(dateTimer))
const datePresets = computed(() => ['今天', '明天', '后天'].map((label, offset) => ({
  label, value: new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date(clock.value + offset * 86400000)),
})))
function pickDate(value: string) { date.value = date.value === value ? '' : value; search() }
const discoveryQuery = ref({ ...route.query })
watch(() => route.fullPath, () => { if (route.path === '/trips') discoveryQuery.value = { ...route.query } }, { flush: 'sync' })
const url = computed(() => {
  const params = new URLSearchParams({ sort: 'DEPARTURE', minSeats: String(discoveryQuery.value.minSeats || '1') })
  for (const key of ['origin', 'destination', 'travelMode']) if (typeof discoveryQuery.value[key] === 'string') params.set(key, discoveryQuery.value[key])
  const day = String(discoveryQuery.value.date || '')
  if (day) {
    params.set('date', day)
    params.set('from', `${day}T${discoveryQuery.value.departureFrom || '00:00'}:00+08:00`)
    params.set('to', `${day}T${discoveryQuery.value.departureTo || '23:59'}:59+08:00`)
  }
  return '/trips?' + params
})
watch(discoveryQuery, query => {
  sessionStorage.setItem('waygo.trips.query', JSON.stringify(query))
  localStorage.setItem('waygo.trips.query', JSON.stringify(query))
  origin.value = String(query.origin || ''); destination.value = String(query.destination || '')
  date.value = String(query.date || ''); mode.value = String(query.travelMode || '')
  departureFrom.value = String(query.departureFrom || ''); departureTo.value = String(query.departureTo || '')
  seats.value = String(query.minSeats || '1')
})
const { items: trips, loading, initialized, error, load, nextCursor } = useCollection<Trip>(() => url.value)
const activeAdvancedCount = computed(() => {
  let count = 0
  if (departureFrom.value) count++
  if (departureTo.value) count++
  if (seats.value && seats.value !== '1') count++
  return count
})
function swapStations() {
  const nextOrigin = destination.value
  const nextDestination = origin.value
  origin.value = nextOrigin
  destination.value = nextDestination
  if (origin.value || destination.value) search()
}
function search() {
  validation.value = ''
  if ((departureFrom.value || departureTo.value) && !date.value) { validation.value = '请先选择日期，再筛选出发时间。'; return }
  if (departureFrom.value && departureTo.value && departureFrom.value > departureTo.value) { validation.value = '最晚出发时间应晚于最早出发时间。'; return }
  const query = Object.fromEntries(Object.entries({ origin: origin.value.trim(), destination: destination.value.trim(), date: date.value, travelMode: mode.value, departureFrom: departureFrom.value, departureTo: departureTo.value, minSeats: seats.value }).filter(([, value]) => value))
  void router.replace({ path: '/trips', query })
}
function clear() { origin.value = ''; destination.value = ''; date.value = ''; mode.value = ''; departureFrom.value = ''; departureTo.value = ''; seats.value = '1'; search() }
</script>

<template>
  <div class="page">
    <section
      class="discover"
      aria-labelledby="discover-title"
    >
      <div class="discover-heading">
        <div>
          <p class="eyebrow">
            {{ date ? date : 'FIND YOUR WAY' }}
          </p><h1 id="discover-title">
            {{ route.query.destination ? `去${route.query.destination}` : '找到同路的行程' }}
          </h1>
        </div><RouterLink
          class="add-trip"
          to="/trips/new"
          aria-label="发布行程"
        >
          <van-icon
            name="plus"
            aria-hidden="true"
          /><span class="button-label">发布行程</span>
        </RouterLink>
      </div>
      <form
        aria-label="搜索行程"
        @submit.prevent="search"
      >
        <div class="station-pair">
          <button
            type="button"
            class="station-swap"
            aria-label="交换起终点"
            @click="swapStations"
          >
            <van-icon
              name="exchange"
              aria-hidden="true"
            />
          </button>
          <div class="station-field">
            <i aria-hidden="true">A</i><span><small>FROM</small><PlacePicker
              v-model="origin"
              label="出发地"
              field="search-origin"
              compact
              optional
              placeholder="从哪里出发"
              :maxlength="120"
            /></span>
          </div><div class="station-field">
            <i aria-hidden="true">B</i><span><small>TO</small><PlacePicker
              v-model="destination"
              label="目的地"
              field="search-destination"
              compact
              optional
              placeholder="想去哪里"
              :maxlength="120"
            /></span>
          </div>
        </div>
        <div class="filters">
          <label class="filter-control"><span>日期</span><input
            v-model="date"
            type="date"
            aria-label="出发日期"
            @change="search"
          ></label>
          <div
            class="quick-dates"
            role="group"
            aria-label="快捷日期"
          >
            <button
              v-for="preset in datePresets"
              :key="preset.value"
              type="button"
              class="chip"
              :class="{ on: date === preset.value }"
              :aria-pressed="date === preset.value"
              @click="pickDate(preset.value)"
            >
              {{ preset.label }}
            </button>
          </div>
          <label class="filter-control"><select
            v-model="mode"
            aria-label="出行方式"
            @change="search"
          ><option value="">全部方式</option><option value="TAXI">一起打车</option><option value="HAS_CAR">已有车辆</option><option value="EITHER">方式均可</option></select></label><button
            class="chip on"
            type="submit"
          >
            查找行程
          </button>
        </div>
        <details
          :open="desktopFiltersOpen"
          class="advanced-filters"
          @toggle="desktopFiltersOpen = ($event.target as HTMLDetailsElement).open"
        >
          <summary>
            <span>更多筛选<span
              v-if="activeAdvancedCount"
              class="filter-badge"
            >{{ activeAdvancedCount }}</span></span><van-icon
              name="arrow-down"
              aria-hidden="true"
            />
          </summary><div class="filters">
            <label class="filter-control"><span>从</span><input
              v-model="departureFrom"
              type="time"
              aria-label="最早出发时间"
            ></label><label class="filter-control"><span>至</span><input
              v-model="departureTo"
              type="time"
              aria-label="最晚出发时间"
            ></label><label class="filter-control"><select
              v-model="seats"
              aria-label="最少余位"
            ><option value="1">至少 1 个余位</option><option value="2">至少 2 个余位</option><option value="3">至少 3 个余位</option></select></label><button
              class="text-button"
              type="button"
              @click="clear"
            >
              清除筛选
            </button>
          </div>
        </details>
        <button
          type="button"
          class="button outline mobile-filters-trigger"
          @click="mobileFiltersOpen = true"
        >
          <span>更多筛选<span
            v-if="activeAdvancedCount"
            class="filter-badge"
          >{{ activeAdvancedCount }}</span></span><van-icon
            name="sliders"
            aria-hidden="true"
          />
        </button>
        <p
          v-if="validation"
          class="form-error"
          role="alert"
        >
          {{ validation }}
        </p>
      </form>
      <div class="list-head">
        <h2>符合条件的行程</h2><span class="sort-label"><van-icon
          name="clock-o"
          aria-hidden="true"
        />按出发时间排序</span>
      </div>
      <p
        class="loading-status"
        role="status"
      >
        {{ !initialized && loading ? '正在载入行程…' : '' }}
      </p>
      <TripLoading v-if="!initialized && loading" />
      <FeedbackState
        v-else-if="!trips.length && (!initialized || error)"
        :loading="loading"
        :error="error"
        title="当前没有可申请的行程"
        description="保留你刚才选的条件，试着扩大出发时段，或看看前后一天。"
        @retry="load()"
      >
        <button
          class="button blue"
          @click="clear"
        >
          清除筛选
        </button>
      </FeedbackState>
      <FeedbackState
        v-else-if="!trips.length"
        title="当前没有可申请的行程"
        description="保留你刚才选的条件，试着扩大出发时段，或看看前后一天。"
      >
        <button
          class="button blue"
          @click="clear"
        >
          清除筛选
        </button>
      </FeedbackState>
      <div v-else>
        <p
          v-if="loading"
          class="collection-refresh"
          role="status"
        >
          正在更新行程…
        </p>
        <p
          v-if="error"
          class="collection-refresh"
          role="alert"
        >
          {{ error }} <button
            class="text-button"
            type="button"
            @click="load()"
          >
            重新尝试
          </button>
        </p>
        <TransitionGroup
          name="list"
          tag="div"
          class="trip-list"
        >
          <TripCard
            v-for="trip in trips"
            :key="trip.tripId"
            :trip="trip"
          />
        </TransitionGroup>
      </div>
      <button
        v-if="nextCursor"
        class="button outline load-more"
        :disabled="loading"
        @click="load(true)"
      >
        加载更多行程
      </button>
    </section>
    <SlidePanel
      :open="mobileFiltersOpen"
      title="更多筛选"
      @close="mobileFiltersOpen = false"
    >
      <div class="panel-filter-fields">
        <label class="filter-control"><span>最早出发</span><input
          v-model="departureFrom"
          type="time"
          aria-label="最早出发时间"
        ></label><label class="filter-control"><span>最晚出发</span><input
          v-model="departureTo"
          type="time"
          aria-label="最晚出发时间"
        ></label><label class="filter-control"><span>最少余位</span><select
          v-model="seats"
          aria-label="最少余位"
        ><option value="1">至少 1 个余位</option><option value="2">至少 2 个余位</option><option value="3">至少 3 个余位</option></select></label>
      </div><template #footer>
        <div class="action-row panel-actions">
          <button
            class="button outline"
            type="button"
            @click="clear(); mobileFiltersOpen = false"
          >
            清除筛选
          </button><button
            class="button primary"
            type="button"
            @click="search(); mobileFiltersOpen = false"
          >
            应用筛选
          </button>
        </div>
      </template>
    </SlidePanel>
  </div>
</template>
