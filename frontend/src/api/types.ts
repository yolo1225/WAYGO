export interface PublicProfile {
  userId: string
  nickname: string | null
  school?: string | null
  college?: string | null
  gender?: string | null
  avatarUrl?: string | null
}
export interface Trip {
  tripId: string
  version?: string
  origin: { text: string }
  destination: { text: string }
  departureStart: string
  departureEnd: string
  timeMode?: string
  arrivalDeadline?: string | null
  travelMode: string
  desiredCompanions?: number
  passengerSeats?: number | null
  capacity?: number
  confirmedCount?: number
  remainingSeats: number
  owner?: PublicProfile
  status?: string
  paused?: boolean
  notes?: string | null
  costNotes?: string | null
  groupConversationId?: string | null
  viewerApplicationStatus?: string | null
}
export interface Page<T> { items: T[]; nextCursor: string | null }
export const travelModes: Record<string, string> = { TAXI: '一起打车', HAS_CAR: '已有车辆', EITHER: '方式均可' }
export const applicationStates: Record<string, string> = { PENDING: '待审核', ACCEPTED: '已接受', REJECTED: '已拒绝', WITHDRAWN: '已撤回', TERMINATED: '已终止' }
export function timeLabel(value?: string | null) {
  return value ? new Date(value).toLocaleTimeString('zh-CN', { timeZone: 'Asia/Shanghai', hour: '2-digit', minute: '2-digit', hour12: false }) : '时间待补充'
}
export function dateLabel(value?: string | null) {
  return value ? new Date(value).toLocaleDateString('zh-CN', { timeZone: 'Asia/Shanghai', month: 'long', day: 'numeric', weekday: 'short' }) : '日期待补充'
}
export function tripStatus(trip: Pick<Trip, 'status' | 'paused' | 'remainingSeats'>) {
  return trip.status === 'CANCELLED' ? '已取消' : trip.status === 'EXPIRED' ? '已过期' : trip.paused ? '已暂停' : trip.remainingSeats === 0 ? '已满员' : '招募中'
}
