import { useCallback, useEffect, useRef, useState } from 'react'
import { fetchFacets, searchMessages } from './api.js'
import Filters from './components/Filters.jsx'
import ResultsTable from './components/ResultsTable.jsx'

export const PAGE_SIZE = 50
const EMPTY_FILTERS = { tenant: '', locale: '', module: '' }

export default function App() {
  const [facets, setFacets] = useState(null)
  const [filters, setFilters] = useState(EMPTY_FILTERS)
  const [items, setItems] = useState([])
  const [nextCursor, setNextCursor] = useState(null)
  const [loading, setLoading] = useState(true) // the first page loads on mount
  const [error, setError] = useState(null)
  const [searchId, setSearchId] = useState(0) // bump to restart the current search

  // The in-flight request. Aborted when filters change, so a slow old response can never
  // be appended to the list of a newer search.
  const inFlight = useRef(null)

  const run = useCallback(async (cursor) => {
    inFlight.current?.abort()
    const controller = new AbortController()
    inFlight.current = controller
    try {
      const page = await searchMessages({ ...filters, limit: PAGE_SIZE, cursor }, controller.signal)
      setItems((prev) => (cursor ? [...prev, ...page.items] : page.items))
      setNextCursor(page.next_cursor)
    } catch (e) {
      if (e.name !== 'AbortError') setError(e)
    } finally {
      if (inFlight.current === controller) {
        inFlight.current = null
        setLoading(false)
      }
    }
  }, [filters])

  useEffect(() => {
    const controller = new AbortController()
    fetchFacets(controller.signal).then(setFacets).catch((e) => {
      if (e.name !== 'AbortError') setError(e)
    })
    return () => controller.abort()
  }, [])

  // New filters (or a restart) => fresh iteration from the first page.
  useEffect(() => {
    // Fetching is the external sync this effect exists for; run() only sets state after its await.
    // oxlint-disable-next-line react/set-state-in-effect
    run(null)
    return () => inFlight.current?.abort()
  }, [run, searchId])

  // Clear the old iteration in the event that starts a new one, so stale rows never mix with new ones.
  const startNewSearch = (nextFilters) => {
    setItems([])
    setNextCursor(null)
    setError(null)
    setLoading(true)
    if (nextFilters) setFilters(nextFilters)
    else setSearchId((n) => n + 1)
  }

  const loadMore = () => {
    setError(null)
    setLoading(true)
    run(nextCursor)
  }

  const finished = !loading && !error && nextCursor === null

  return (
    <main>
      <header>
        <h1>Localization Message Browser</h1>
        <Filters facets={facets} value={filters} onChange={startNewSearch} />
      </header>

      {error && (
        <div className="error" role="alert">
          <strong>{error.code === 'invalid_cursor' ? 'Your position in the results is no longer valid.' : 'Something went wrong.'}</strong>{' '}
          {error.message}
          <button type="button" onClick={() => startNewSearch(null)}>
            Restart search
          </button>
        </div>
      )}

      <p className="status" aria-live="polite">
        {items.length} message{items.length === 1 ? '' : 's'} shown
        {finished && items.length > 0 && ' — end of results'}
      </p>

      {finished && items.length === 0 ? (
        <p className="empty">No messages match these filters.</p>
      ) : (
        <ResultsTable items={items} />
      )}

      <div className="footer">
        {nextCursor !== null && (
          <button type="button" onClick={loadMore} disabled={loading}>
            {loading ? 'Loading…' : 'Load more'}
          </button>
        )}
        {loading && nextCursor === null && <span>Loading…</span>}
      </div>
    </main>
  )
}
