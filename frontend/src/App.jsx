import ErrorBanner from './components/ErrorBanner/ErrorBanner.jsx'
import Filters from './components/Filters/Filters.jsx'
import LoadMoreButton from './components/LoadMoreButton/LoadMoreButton.jsx'
import ResultsTable from './components/ResultsTable/ResultsTable.jsx'
import { useFacets } from './hooks/useFacets.js'
import { useMessageSearch } from './hooks/useMessageSearch.js'

export default function App() {
  const { facets, error: facetsError } = useFacets()
  const search = useMessageSearch()
  const { items, loading, error, hasMore, finished } = search

  return (
    <main>
      <header>
        <h1>Localization Message Browser</h1>
        <Filters facets={facets} value={search.filters} onChange={search.changeFilters} />
      </header>

      {facetsError && <ErrorBanner error={facetsError} />}
      {error && <ErrorBanner error={error} onRestart={search.restart} />}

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
        {hasMore && <LoadMoreButton onClick={search.loadMore} loading={loading} />}
        {loading && !hasMore && <span>Loading…</span>}
      </div>
    </main>
  )
}
