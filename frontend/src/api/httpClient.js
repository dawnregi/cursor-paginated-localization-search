/** Error carrying the backend's machine-readable code (e.g. "invalid_cursor"). */
export class ApiError extends Error {
  constructor(status, code, message) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

/** GET a JSON resource. Non-2xx responses become an ApiError built from the backend's {error, message} body. */
export async function getJson(url, signal) {
  let res
  try {
    res = await fetch(url, { signal, headers: { Accept: 'application/json' } })
  } catch (e) {
    if (e.name === 'AbortError') throw e
    throw new ApiError(0, 'network_error', 'Cannot reach the server')
  }
  const body = await res.json().catch(() => null)
  if (!res.ok) {
    if (!body && [502, 503, 504].includes(res.status)) {
      // A gateway (Vite's dev proxy, a load balancer) answered because the backend did not.
      throw new ApiError(res.status, 'server_unavailable', 'Check that the backend is running, then retry.')
    }
    throw new ApiError(res.status, body?.error ?? 'http_error', body?.message ?? `Request failed (${res.status})`)
  }
  return body
}
