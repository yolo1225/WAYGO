<script setup>
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { apiClient } from '../api/client'

const route = useRoute()
const profile = ref(null)
const error = ref('')

onMounted(async () => {
  try {
    const result = await apiClient.get(`/users/${encodeURIComponent(String(route.params.userId))}/profile`)
    profile.value = result.data
  } catch {
    error.value = '这份资料当前不可见。'
  }
})
</script>

<template>
  <section class="workspace-page">
    <article v-if="profile" class="panel public-profile">
      <img v-if="profile.avatarUrl" :src="profile.avatarUrl" alt="头像" />
      <p class="eyebrow">WAYGO · 公开资料</p>
      <h1>{{ profile.nickname }}</h1>
      <dl>
        <div v-if="profile.school"><dt>学校</dt><dd>{{ profile.school }} · 未核验</dd></div>
        <div v-if="profile.college"><dt>学院</dt><dd>{{ profile.college }} · 未核验</dd></div>
        <div><dt>性别</dt><dd>{{ profile.gender === 'MALE' ? '男' : profile.gender === 'FEMALE' ? '女' : profile.gender === 'NON_BINARY' ? '非二元' : profile.gender === 'OTHER' ? '其他' : '未公开' }}</dd></div>
      </dl>
    </article>
    <p v-else-if="error" class="form-error" role="alert">{{ error }}</p>
    <p v-else role="status">正在载入资料…</p>
  </section>
</template>
