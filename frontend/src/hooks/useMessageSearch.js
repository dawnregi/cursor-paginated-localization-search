import { useCallback, useEffect, useRef, useState } from 'react'
import { searchMessages } from '../api/messagesApi.js'
import { EMPTY_FILTERS, PAGE_SIZE } from '../constants/index.js'

/**
 * Cursor-driven search state: the current filters, every row loaded so far, and the cursor for the next page.
 * Changing filters (or restarting) begins a fresh iteration; loadMore() appends the next page.
 */
export function useMessageSearch() {
  const [filters, setFilters] = useState(EMPTY_FILTERS)
  const [items, setItems] = useState([])
  const [nextCursor, setNextCursor] = useState(null)
  const [loading, setLoading] = useState(true) // the first page loads on mount
  const [error, setError] = useState(null)
  const [searchId, setSearchId] = useState(0) // bump to restart the current search

  // The in-flight request. Aborted when a new search starts, so a slow old response can never
  // be appended to the list of a newer search.
  const inFlight = useRef(null)

  const fetchPage = useCallback(async (cursor) => {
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

  // New filters (or a restart) => fresh iteration from the first page.
  useEffect(() => {
    // Fetching is the external sync this effect exists for; fetchPage() only sets state after its await.
    // oxlint-disable-next-line react/set-state-in-effect
    fetchPage(null)
    return () => inFlight.current?.abort()
  }, [fetchPage, searchId])

  // Clear the old iteration in the event that starts a new one, so stale rows never mix with new ones.
  const startNewSearch = (nextFilters) => {
    // Abort now, not when the effect re-runs: a response arriving in between would otherwise be
    // appended to the freshly cleared list.
    inFlight.current?.abort()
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
    fetchPage(nextCursor)
  }

  return {
    filters,
    items,
    loading,
    error,
    hasMore: nextCursor !== null,
    finished: !loading && !error && nextCursor === null,
    changeFilters: (next) => startNewSearch(next),
    restart: () => startNewSearch(null),
    loadMore,
  }
}
