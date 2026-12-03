import { useCallback, useEffect, useRef, useState } from 'react'
import { fetchFacets } from '../api/messagesApi.js'

/**
 * Loads the distinct tenant/locale/module values for the filter dropdowns.
 * reload() fetches them again, e.g. when the user restarts a search after the backend was unreachable.
 */
export function useFacets() {
  const [facets, setFacets] = useState(null)
  const [error, setError] = useState(null)
  const inFlight = useRef(null)

  const load = useCallback(async () => {
    inFlight.current?.abort()
    const controller = new AbortController()
    inFlight.current = controller
    try {
      const result = await fetchFacets(controller.signal)
      setFacets(result)
      setError(null)
    } catch (e) {
      if (e.name !== 'AbortError') setError(e)
    }
  }, [])

  useEffect(() => {
    // Fetching is the external sync this effect exists for; load() only sets state after its await.
    // oxlint-disable-next-line react/set-state-in-effect
    load()
    return () => inFlight.current?.abort()
  }, [load])

  return { facets, error, reload: load }
}
