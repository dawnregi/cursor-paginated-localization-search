import { FILTER_FIELDS } from '../../constants/index.js'

export default function Filters({ facets, value, onChange, disabled }) {
  return (
    <div className="filters">
      {FILTER_FIELDS.map(({ key, label, facet }) => (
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
