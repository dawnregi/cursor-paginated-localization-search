import { afterEach, describe, expect, it, vi } from 'vitest'
import { searchMessages } from './messagesApi.js'
import { ApiError } from './httpClient.js'

const respond = (status, body) => vi.fn(() => Promise.resolve(new Response(JSON.stringify(body), { status })))

afterEach(() => vi.restoreAllMocks())

describe('searchMessages', () => {
  it('sends only the filters that are set, plus limit and cursor', async () => {
    globalThis.fetch = respond(200, { items: [], next_cursor: null, limit: 50 })
    await searchMessages({ tenant: 'pb', locale: '', module: undefined, limit: 50, cursor: 'abc' })
    const url = new URL(fetch.mock.calls[0][0], 'http://localhost')
    expect(url.pathname).toBe('/api/messages')
    expect(Object.fromEntries(url.searchParams)).toEqual({ tenant: 'pb', limit: '50', cursor: 'abc' })
  })

  it('turns a backend error body into an ApiError with its code', async () => {
    globalThis.fetch = respond(400, { error: 'invalid_cursor', message: 'Cursor failed integrity check' })
    await expect(searchMessages({ cursor: 'bad' })).rejects.toMatchObject({
      name: 'ApiError', status: 400, code: 'invalid_cursor', message: 'Cursor failed integrity check',
    })
  })

  it('turns a gateway error without a JSON body into a friendly server_unavailable error', async () => {
    globalThis.fetch = vi.fn(() => Promise.resolve(new Response('Bad Gateway', { status: 502 })))
    const err = await searchMessages({}).catch((e) => e)
    expect(err.code).toBe('server_unavailable')
    expect(err.message).toMatch(/backend is running/)
  })

  it('reports an unreachable server as a network_error', async () => {
    globalThis.fetch = vi.fn(() => Promise.reject(new TypeError('Failed to fetch')))
    const err = await searchMessages({}).catch((e) => e)
    expect(err).toBeInstanceOf(ApiError)
    expect(err.code).toBe('network_error')
  })
})
