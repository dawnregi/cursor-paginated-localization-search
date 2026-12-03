import { COLUMNS } from '../../constants/index.js'

export default function ResultsTable({ items }) {
  return (
    <div className="max-h-[70vh] overflow-auto rounded-lg border border-slate-200 bg-white shadow-sm">
      <table className="w-full border-collapse text-left text-[13px]">
        <thead>
          <tr>
            {COLUMNS.map((c) => (
              <th
                key={c}
                className="sticky top-0 z-10 border-b border-slate-200 bg-slate-50 px-3 py-2 font-semibold whitespace-nowrap text-slate-700"
              >
                {c}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {items.map((m) => (
            <tr key={m.id} className="odd:bg-white even:bg-slate-50/60 hover:bg-blue-50">
              {COLUMNS.map((c) => (
                <td
                  key={c}
                  className={`border-b border-slate-100 px-3 py-2 text-slate-800 ${
                    c === 'message' ? 'min-w-72 whitespace-normal' : 'whitespace-nowrap'
                  }`}
                >
                  {m[c]}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
