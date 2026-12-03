import { COLUMNS } from '../../constants/index.js'

export default function ResultsTable({ items }) {
  return (
    <div className="table-wrap">
      <table>
        <thead>
          <tr>
            {COLUMNS.map((c) => (
              <th key={c}>{c}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {items.map((m) => (
            <tr key={m.id}>
              {COLUMNS.map((c) => (
                <td key={c} className={c === 'message' ? 'msg' : undefined}>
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
