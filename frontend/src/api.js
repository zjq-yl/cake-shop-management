import {demoApi} from './demo-api'
export class ApiError extends Error {
  constructor(message, status, code, data) { super(message); Object.assign(this, {status, code, data}) }
}

export async function api(path, {method = 'GET', body, signal} = {}) {
  if(import.meta.env.MODE==='demo')return demoApi(path,{method,body,signal})
  let response
  try {
    const headers = body instanceof FormData ? {} : {'Content-Type': 'application/json'}
    if (!['GET','HEAD','OPTIONS'].includes(method)) {
      const tokenResponse = await fetch('/api/csrf', {credentials:'same-origin',signal})
      if(!tokenResponse.ok) throw new Error('Could not load CSRF token')
      const {data} = await tokenResponse.json()
      headers[data.headerName] = data.token
    }
    response = await fetch('/api' + path, {
      method, credentials: 'same-origin', signal,
      headers,
      body: body === undefined ? undefined : body instanceof FormData ? body : JSON.stringify(body)
    })
  } catch (error) {
    if (error.name === 'AbortError') throw error
    throw new ApiError('暂时无法连接门店服务，请稍后重试。', 0, 'NETWORK_ERROR')
  }
  const result = await response.json().catch(() => ({}))
  if (!response.ok) {
    if (response.status === 401) window.dispatchEvent(new Event('session-expired'))
    const message = response.status === 401 ? (result.code==='INVALID_CREDENTIALS'?result.message:'请登录后继续操作') : response.status === 403 ? '当前账号没有此操作权限' : (result.code==='VALIDATION_ERROR'?Object.values(result.data||{}).join('；'):result.message) || '操作失败，请刷新后重试'
    throw new ApiError(message, response.status, result.code, result.data)
  }
  return result.data
}

export async function allPages(path) {
  const separator = path.includes('?') ? '&' : '?'
  const first = await api(`${path}${separator}page=0&size=100`)
  if (Array.isArray(first)) return first
  const items = [...first.items]
  for (let page = 1; items.length < first.total; page++) {
    const next = await api(`${path}${separator}page=${page}&size=100`)
    if (!next.items.length) break
    items.push(...next.items)
  }
  return items
}
