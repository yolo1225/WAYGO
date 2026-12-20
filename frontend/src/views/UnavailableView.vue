<script setup lang="ts">
import { useRoute } from 'vue-router'
const route = useRoute()
</script>
<template>
  <section class="page">
    <article class="surface">
      <p class="eyebrow">
        WAYGO
      </p><h1>{{ route.path.startsWith('/admin') ? '此页面不可用' : '没有找到这个页面' }}</h1><p>{{ route.path.startsWith('/admin') ? '管理后台属于后续独立实现范围。当前用户端未开放管理员页面，也不会展示受保护的管理数据。' : '链接可能有误，或页面已经移除。' }}</p><RouterLink
        class="button primary"
        to="/trips"
      >
        返回行程大厅
      </RouterLink>
    </article>
  </section>
</template>
