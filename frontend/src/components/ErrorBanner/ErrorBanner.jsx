export default function ErrorBanner({ error, onRestart }) {
  const title = error.code === 'invalid_cursor'
    ? 'Your position in the results is no longer valid.'
    : 'Something went wrong.'
  return (
    <div className="error" role="alert">
      <strong>{title}</strong> {error.message}
      {onRestart && (
        <button type="button" onClick={onRestart}>
          Restart search
        </button>
      )}
    </div>
  )
}
