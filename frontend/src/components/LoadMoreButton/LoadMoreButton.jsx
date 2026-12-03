export default function LoadMoreButton({ onClick, loading }) {
  return (
    <button type="button" onClick={onClick} disabled={loading}>
      {loading ? 'Loading…' : 'Load more'}
    </button>
  )
}
