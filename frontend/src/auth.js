import {ref, computed} from 'vue'
import {api} from './api'

export const currentUser = ref(null)
export const authVisible = ref(false)
export const authReady = ref(false)
export const roleNames = {ADMIN:'管理员', STAFF:'店员', CUSTOMER:'顾客'}
export const currentRole = computed(() => roleNames[currentUser.value?.role] || '顾客')
export async function restoreSession() {
  try { currentUser.value = await api('/me') }
  catch (error) { if (error.status !== 401 && error.status !== 403) throw error }
  finally { authReady.value = true }
}
export async function signOut() {
  await api('/auth/logout', {method:'POST'})
  currentUser.value = null
}
export function requireLogin() {
  if (currentUser.value) return true
  authVisible.value = true
  return false
}
window.addEventListener('session-expired', () => { currentUser.value = null })
