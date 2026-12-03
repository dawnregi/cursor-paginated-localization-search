import ErrorBanner from './components/ErrorBanner/ErrorBanner.jsx'
import Filters from './components/Filters/Filters.jsx'
import LoadMoreButton from './components/LoadMoreButton/LoadMoreButton.jsx'
import ResultsTable from './components/ResultsTable/ResultsTable.jsx'
import { useFacets } from './hooks/useFacets.js'
import { useMessageSearch } from './hooks/useMessageSearch.js'

export default function App() {
  const { facets, error: facetsError, reload: reloadFacets } = useFacets()
  const search = useMessageSearch()
  const { items, loading, error, hasMore, finished } = search

  // Restarting also retries the filter values if they failed to load (e.g. the backend was down at page load).
  const restart = () => {
    if (facetsError || !facets) reloadFacets()
    search.restart()
  }

  return (
    <div className="min-h-screen bg-slate-100 font-sans text-slate-900">
      <main className="mx-auto max-w-screen-2xl p-6">
        <header className="mb-4">
          <h1 className="mb-4 text-2xl font-semibold tracking-tight">Localization Message Browser</h1>
          <Filters facets={facets} value={search.filters} onChange={search.changeFilters} />
        </header>

        {/* One banner: a search error (with Restart) takes precedence; a facets-only failure also offers Restart. */}
        {error ? (
          <ErrorBanner error={error} onRestart={restart} />
        ) : (
          facetsError && <ErrorBanner error={facetsError} onRestart={restart} />
        )}

        <p className="mb-2 text-sm text-slate-500" aria-live="polite">
          {items.length} message{items.length === 1 ? '' : 's'} shown
          {finished && items.length > 0 && ' — end of results'}
        </p>

        {finished && items.length === 0 ? (
          <p className="rounded-lg border border-slate-200 bg-white p-8 text-center text-slate-500">
            No messages match these filters.
          </p>
        ) : (
          <ResultsTable items={items} />
        )}

        <div className="my-4 flex justify-center">
          {hasMore && <LoadMoreButton onClick={search.loadMore} loading={loading} />}
          {loading && !hasMore && <span className="text-sm text-slate-500">Loading…</span>}
        </div>
      </main>
    </div>
  )
}
