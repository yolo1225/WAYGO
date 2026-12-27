/** Only known profile entry pages may be used as a return destination. */
export function profileReturnTarget(value: unknown): { to: string; label: string } {
  const fallback = { to: '/trips', label: '返回行程大厅' }
  if (typeof value !== 'string' || value.includes('\\') || Array.from(value).some(char => char.charCodeAt(0) < 32 || char.charCodeAt(0) === 127)) return fallback
  const path = value.split(/[?#]/, 1)[0]
  if (path && /^\/trips\/\d+$/.test(path)) return { to: value, label: '返回行程详情' }
  if (path && /^\/messages\/\d+$/.test(path)) return { to: value, label: '返回会话' }
  const labels: Record<string, string> = { '/trips': '返回行程大厅', '/my-trips': '返回我的行程', '/profile': '返回我的资料', '/messages': '返回消息' }
  return path && labels[path] ? { to: value, label: labels[path] } : fallback
}
