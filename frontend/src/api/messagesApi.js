import { getJson } from './httpClient.js'

export function fetchFacets(signal) {
  return getJson('/api/facets', signal)
}

/** One page of messages. Empty filters are omitted; cursor is the previous page's next_cursor. */
export function searchMessages({ tenant, locale, module, limit, cursor }, signal) {
  const params = new URLSearchParams()
  if (tenant) params.set('tenant', tenant)
  if (locale) params.set('locale', locale)
  if (module) params.set('module', module)
  if (limit) params.set('limit', String(limit))
  if (cursor) params.set('cursor', cursor)
  return getJson(`/api/messages?${params}`, signal)
}
