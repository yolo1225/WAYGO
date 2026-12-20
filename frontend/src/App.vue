<template>
  <div class="app-shell">
    <header class="topbar">
      <RouterLink class="brand" to="/trips"><span class="brand-mark">↗</span><span>WAYGO</span></RouterLink>
      <nav class="main-nav" aria-label="主导航">
        <RouterLink to="/trips">发现</RouterLink><RouterLink to="/my-trips">行程</RouterLink><RouterLink to="/profile">我的</RouterLink>
      </nav>
      <RouterLink class="login-link" to="/profile">我的资料</RouterLink>
    </header>
    <main id="main-content"><RouterView /></main>
  </div>
</template>
