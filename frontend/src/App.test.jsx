import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import App from './App.jsx'

const FACETS = { tenants: ['mz', 'pb'], locales: ['en_IN'], modules: ['pgr'] }

const row = (id, tenant = 'pb') => ({
  id, tenant, locale: 'en_IN', module: 'pgr', code: `C_${id}`, message: `text ${id}`,
  created_at: '2026-06-01T00:00:00.000Z', updated_at: '2026-06-01T00:00:00.000Z',
})

const json = (status, body) => Promise.resolve(new Response(JSON.stringify(body), {
  status, headers: { 'Content-Type': 'application/json' },
}))

/** Routes mocked fetch calls; `pages` maps a request URL's query string to a response. */
function mockApi(searchHandler) {
  const calls = []
  globalThis.fetch = vi.fn((url) => {
    const u = new URL(url, 'http://localhost')
    if (u.pathname === '/api/facets') return json(200, FACETS)
    calls.push(u.searchParams)
    return searchHandler(u.searchParams)
  })
  return calls
}

const bodyRows = () => within(screen.getByRole('table')).getAllByRole('row').slice(1)

beforeEach(() => vi.restoreAllMocks())

describe('App', () => {
  it('Load more sends the cursor and appends the next page', async () => {
    const calls = mockApi((p) => p.get('cursor') === 'CUR1'
      ? json(200, { items: [row('m3')], next_cursor: null, limit: 50 })
      : json(200, { items: [row('m1'), row('m2')], next_cursor: 'CUR1', limit: 50 }))

    render(<App />)
    await waitFor(() => expect(bodyRows()).toHaveLength(2))

    await userEvent.click(screen.getByRole('button', { name: 'Load more' }))

    await waitFor(() => expect(bodyRows()).toHaveLength(3))
    expect(calls.at(-1).get('cursor')).toBe('CUR1')
    expect(bodyRows().map((r) => r.cells[0].textContent)).toEqual(['m1', 'm2', 'm3'])
    expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument()
    expect(screen.getByText(/end of results/)).toBeInTheDocument()
  })

  it('changing a filter starts a new search without a cursor and replaces the rows', async () => {
    const calls = mockApi((p) => p.get('tenant') === 'mz'
      ? json(200, { items: [row('z1', 'mz')], next_cursor: null, limit: 50 })
      : json(200, { items: [row('m1'), row('m2')], next_cursor: 'CUR1', limit: 50 }))

    render(<App />)
    await waitFor(() => expect(bodyRows()).toHaveLength(2))
    await waitFor(() => expect(screen.getByRole('option', { name: 'mz' })).toBeInTheDocument())

    await userEvent.selectOptions(screen.getByLabelText('Tenant'), 'mz')

    await waitFor(() => expect(bodyRows()).toHaveLength(1))
    expect(bodyRows()[0].cells[0].textContent).toBe('z1')
    const last = calls.at(-1)
    expect(last.get('tenant')).toBe('mz')
    expect(last.has('cursor')).toBe(false)
  })

  it('shows the API error for a rejected cursor and can restart the search', async () => {
    let restarted = false
    mockApi((p) => {
      if (p.get('cursor') === 'BAD') {
        return json(400, { error: 'invalid_cursor', message: 'Cursor failed integrity check' })
      }
      return json(200, { items: [row(restarted ? 'fresh' : 'm1')], next_cursor: restarted ? null : 'BAD', limit: 50 })
    })

    render(<App />)
    await waitFor(() => expect(bodyRows()).toHaveLength(1))
    await userEvent.click(screen.getByRole('button', { name: 'Load more' }))

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Cursor failed integrity check')

    restarted = true
    await userEvent.click(within(alert).getByRole('button', { name: 'Restart search' }))
    await waitFor(() => expect(bodyRows()[0].cells[0].textContent).toBe('fresh'))
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('shows an empty state when nothing matches', async () => {
    mockApi(() => json(200, { items: [], next_cursor: null, limit: 50 }))
    render(<App />)
    expect(await screen.findByText('No messages match these filters.')).toBeInTheDocument()
  })

  it('recovers the filter dropdowns too when restarting after the backend was down', async () => {
    // Backend down at page load: the dev proxy answers 502 with a non-JSON body, for facets and search alike.
    let backendUp = false
    globalThis.fetch = vi.fn((url) => {
      if (!backendUp) return Promise.resolve(new Response('Bad Gateway', { status: 502 }))
      const u = new URL(url, 'http://localhost')
      if (u.pathname === '/api/facets') return json(200, FACETS)
      return json(200, { items: [row('m1')], next_cursor: null, limit: 50 })
    })

    render(<App />)
    // A single banner, not one per failed request, with a friendly message.
    const alert = await screen.findByRole('alert')
    expect(screen.getAllByRole('alert')).toHaveLength(1)
    expect(alert).toHaveTextContent('The server is unreachable.')
    expect(screen.getByLabelText('Tenant').options).toHaveLength(1)

    backendUp = true
    await userEvent.click(within(alert).getByRole('button', { name: 'Restart search' }))

    await waitFor(() => expect(bodyRows()).toHaveLength(1))
    await waitFor(() => expect(screen.getByLabelText('Tenant').options).toHaveLength(3))
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })
})
