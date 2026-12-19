<template>
  <div class="app-shell">
    <header class="topbar">
      <RouterLink
        class="brand"
        to="/trips"
        aria-label="WAYGO 维途首页"
      >
        <span
          class="brand-mark"
          aria-hidden="true"
        >↗</span>
        <span>WAYGO</span>
      </RouterLink>
      <nav
        v-if="!$route.meta.guest"
        class="main-nav"
        aria-label="主导航"
      >
        <RouterLink to="/trips">
          发现
        </RouterLink>
        <RouterLink to="/my-trips">
          行程
        </RouterLink>
        <RouterLink to="/profile">
          我的
        </RouterLink>
      </nav>
      <nav
        v-else
        class="main-nav"
        aria-label="账号"
      >
        <RouterLink to="/login">
          登录
        </RouterLink>
        <RouterLink to="/register">
          注册
        </RouterLink>
      </nav>
    </header>
    <main id="main-content">
      <RouterView />
    </main>
  </div>
</template>

