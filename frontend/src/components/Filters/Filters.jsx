import { FILTER_FIELDS } from '../../constants/index.js'

export default function Filters({ facets, value, onChange, disabled }) {
  return (
    <div className="flex flex-wrap gap-4">
      {FILTER_FIELDS.map(({ key, label, facet }) => (
        <label key={key} className="flex flex-col gap-1 text-xs font-semibold text-slate-600">
          {label}
          <select
            value={value[key]}
            disabled={disabled}
            onChange={(e) => onChange({ ...value, [key]: e.target.value })}
            className="min-w-44 rounded-md border border-slate-300 bg-white px-2 py-1.5 text-sm font-normal text-slate-900 shadow-sm focus:border-blue-500 focus:ring-2 focus:ring-blue-200 focus:outline-none disabled:opacity-60"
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
