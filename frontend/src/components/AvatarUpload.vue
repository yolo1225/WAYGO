<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useId, watch } from 'vue'
import { apiClient } from '../api/client'
import { apiError } from '../composables/useCollection'
import { useToast } from '../composables/useToast'
import { useSessionStore } from '../stores/session'

const props = defineProps<{ disabled?: boolean; compact?: boolean }>()
const emit = defineEmits<{ busy: [value: boolean] }>()
const session = useSessionStore(), toast = useToast()
const helpId = `avatar-help-${useId()}`
const input = ref<HTMLInputElement>()
const uploading = ref(false), error = ref(''), preview = ref(''), imageFailed = ref(false)
let mounted = true
const source = computed(() => {
  if (preview.value) return preview.value
  const url = session.profile?.avatarUrl
  return url ? `${url}${url.includes('?') ? '&' : '?'}v=${session.avatarRevision}` : ''
})
watch(source, () => { imageFailed.value = false })
watch(error, value => { if (value && props.compact) toast.error(value) })
function releasePreview() { if (preview.value) URL.revokeObjectURL(preview.value); preview.value = '' }
watch(() => session.account?.userId, () => { releasePreview(); error.value = '' })
onBeforeUnmount(() => { mounted = false; releasePreview() })
async function upload(event: Event) {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0]
  target.value = ''
  if (!file || uploading.value || props.disabled) return
  error.value = ''
  if (!['image/png', 'image/jpeg'].includes(file.type)) { error.value = '请选择 JPG 或 PNG 图片。'; return }
  if (!file.size || file.size > 2 * 1024 * 1024) { error.value = '图片不能为空，且不能超过 2 MiB。'; return }
  const owner = session.account?.userId
  if (!owner) return
  releasePreview(); preview.value = URL.createObjectURL(file)
  uploading.value = true; emit('busy', true)
  const data = new FormData(); data.append('file', file)
  try {
    const response = await apiClient.put<{ avatarUrl: string }>('/me/avatar', data)
    if (session.account?.userId !== owner) return
    session.updateAvatar(owner, response.data.avatarUrl)
    toast.success('头像已更新。')
  } catch (reason) {
    if (mounted && session.account?.userId === owner) error.value = apiError(reason)
  } finally {
    if (mounted) { releasePreview(); uploading.value = false; emit('busy', false) }
  }
}
</script>
<template>
  <div
    class="avatar-upload"
    :class="{ compact }"
  >
    <div class="avatar-upload-row">
      <button
        type="button"
        class="avatar-upload-trigger"
        :disabled="disabled || uploading"
        :aria-label="uploading ? '头像上传中' : '更换头像'"
        :aria-busy="uploading || undefined"
        :aria-describedby="helpId"
        @click="input?.click()"
      >
        <img
          v-if="source && !imageFailed"
          :src="source"
          alt="当前头像"
          width="88"
          height="88"
          @error="imageFailed = true"
        >
        <span
          v-else
          class="avatar-placeholder"
          aria-hidden="true"
        >{{ session.profile?.nickname?.slice(0, 1) || '我' }}</span>
        <span
          class="avatar-camera"
          aria-hidden="true"
        ><van-icon :name="uploading ? 'ellipsis' : 'photograph'" /></span>
      </button>
      <div
        v-if="!compact"
        class="avatar-upload-copy"
      >
        <h2>个人头像</h2><p>点击头像更换</p><small :id="helpId">JPG / PNG · 不超过 2 MiB</small>
      </div>
      <span
        v-else
        :id="helpId"
        class="loading-status"
      >点击头像更换，支持 JPG 或 PNG，不超过 2 MiB</span>
      <input
        ref="input"
        type="file"
        accept="image/png,image/jpeg"
        hidden
        aria-label="选择头像图片"
        :disabled="disabled || uploading"
        @change="upload"
      >
    </div>
    <p
      class="avatar-upload-status"
      :class="{ 'loading-status': compact }"
      role="status"
    >
      {{ uploading ? '正在上传头像…' : '' }}
    </p>
    <p
      v-if="error && !compact"
      class="form-error"
      role="alert"
    >
      {{ error }}
    </p>
  </div>
</template>
<style scoped>
.avatar-upload-row { display:flex; align-items:center; gap:24px; }
.avatar-upload-trigger { position:relative; flex-shrink:0; inline-size:88px; block-size:88px; padding:0; border:0; border-radius:50%; background:var(--waygo-primary-container); color:var(--waygo-primary-deep); }
.avatar-upload-trigger img,.avatar-placeholder { display:grid; place-items:center; inline-size:100%; block-size:100%; border-radius:50%; object-fit:cover; font-size:32px; font-weight:650; }
.avatar-camera { position:absolute; inset-inline-end:-2px; inset-block-end:-2px; display:grid; place-items:center; inline-size:30px; block-size:30px; border:3px solid white; border-radius:50%; background:var(--waygo-ink); color:white; font-size:15px; }
.avatar-upload-copy { min-width:0; }
.avatar-upload-copy h2 { margin:0 0 4px; font-size:18px; }
.avatar-upload-copy p { margin:0 0 4px; font-size:14px; }
.avatar-upload-copy small { color:var(--waygo-muted); font-size:12px; }
.avatar-upload-status { margin:8px 0 0; color:var(--waygo-muted); font-size:13px; }
.avatar-upload-status:empty { margin:0; }
.compact { flex-shrink:0; inline-size:64px; }
.compact .avatar-upload-trigger { inline-size:64px; block-size:64px; }
.compact .avatar-camera { inline-size:25px; block-size:25px; font-size:12px; }
.compact .avatar-placeholder { font-size:22px; }
@media(max-width:599px) { .avatar-upload-row { gap:18px; } }
</style>
