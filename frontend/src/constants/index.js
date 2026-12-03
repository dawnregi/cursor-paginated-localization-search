/** Rows requested per page. The backend accepts 1–200. */
export const PAGE_SIZE = 50

/** Filter dropdowns: query parameter key, label, and the facet list that feeds the options. */
export const FILTER_FIELDS = [
  { key: 'tenant', label: 'Tenant', facet: 'tenants' },
  { key: 'locale', label: 'Locale', facet: 'locales' },
  { key: 'module', label: 'Module', facet: 'modules' },
]

export const EMPTY_FILTERS = { tenant: '', locale: '', module: '' }

/** Result table columns, in display order (field names as returned by the API). */
export const COLUMNS = ['id', 'tenant', 'locale', 'module', 'code', 'message', 'created_at', 'updated_at']
