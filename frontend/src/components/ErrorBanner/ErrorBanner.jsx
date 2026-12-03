export default function ErrorBanner({ error, onRestart }) {
  const TITLES = {
    invalid_cursor: 'Your position in the results is no longer valid.',
    server_unavailable: 'The server is unreachable.',
    network_error: 'The server is unreachable.',
  }
  const title = TITLES[error.code] ?? 'Something went wrong.'
  return (
    <div
      role="alert"
      className="mb-4 flex flex-wrap items-center gap-3 rounded-lg border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-900"
    >
      <span>
        <strong className="font-semibold">{title}</strong> {error.message}
      </span>
      {onRestart && (
        <button
          type="button"
          onClick={onRestart}
          className="rounded-md border border-red-600 bg-white px-3 py-1 text-sm font-medium text-red-700 hover:bg-red-100"
        >
          Restart search
        </button>
      )}
    </div>
  )
}
