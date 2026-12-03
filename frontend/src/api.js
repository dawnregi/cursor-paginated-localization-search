/** Error carrying the backend's machine-readable code (e.g. "invalid_cursor"). */
export class ApiError extends Error {
  constructor(status, code, message) {
    super(message)
    this.status = status
    this.code = code
  }
}

async function request(url, signal) {
  let res
  try {
    res = await fetch(url, { signal, headers: { Accept: 'application/json' } })
  } catch (e) {
    if (e.name === 'AbortError') throw e
    throw new ApiError(0, 'network_error', 'Cannot reach the server')
  }
  const body = await res.json().catch(() => null)
  if (!res.ok) {
    throw new ApiError(res.status, body?.error ?? 'http_error', body?.message ?? `Request failed (${res.status})`)
  }
  return body
}

export function fetchFacets(signal) {
  return request('/api/facets', signal)
}

/** One page of messages. Empty filters are omitted; cursor is the previous page's next_cursor. */
export function searchMessages({ tenant, locale, module, limit, cursor }, signal) {
  const params = new URLSearchParams()
  if (tenant) params.set('tenant', tenant)
  if (locale) params.set('locale', locale)
  if (module) params.set('module', module)
  if (limit) params.set('limit', String(limit))
  if (cursor) params.set('cursor', cursor)
  return request(`/api/messages?${params}`, signal)
}
