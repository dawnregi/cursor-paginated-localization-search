import { useEffect, useState } from 'react'
import { fetchFacets } from '../api/messagesApi.js'

/** Loads the distinct tenant/locale/module values once, for the filter dropdowns. */
export function useFacets() {
  const [facets, setFacets] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchFacets(controller.signal)
      .then(setFacets)
      .catch((e) => {
        if (e.name !== 'AbortError') setError(e)
      })
    return () => controller.abort()
  }, [])

  return { facets, error }
}
