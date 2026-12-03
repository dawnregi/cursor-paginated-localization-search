const FIELDS = [
  { key: 'tenant', label: 'Tenant', facet: 'tenants' },
  { key: 'locale', label: 'Locale', facet: 'locales' },
  { key: 'module', label: 'Module', facet: 'modules' },
]

export default function Filters({ facets, value, onChange, disabled }) {
  return (
    <div className="filters">
      {FIELDS.map(({ key, label, facet }) => (
        <label key={key}>
          {label}
          <select
            value={value[key]}
            disabled={disabled}
            onChange={(e) => onChange({ ...value, [key]: e.target.value })}
          >
            <option value="">All</option>
            {(facets?.[facet] ?? []).map((v) => (
              <option key={v} value={v}>
                {v}
              </option>
            ))}
          </select>
        </label>
      ))}
    </div>
  )
}
