import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import ErrorBanner from './ErrorBanner.jsx'
import { ApiError } from '../../api/httpClient.js'

describe('ErrorBanner', () => {
  it('explains an invalid cursor and offers a restart', async () => {
    const onRestart = vi.fn()
    render(<ErrorBanner error={new ApiError(400, 'invalid_cursor', 'Cursor failed integrity check')} onRestart={onRestart} />)
    expect(screen.getByRole('alert')).toHaveTextContent('no longer valid')
    expect(screen.getByRole('alert')).toHaveTextContent('Cursor failed integrity check')
    await userEvent.click(screen.getByRole('button', { name: 'Restart search' }))
    expect(onRestart).toHaveBeenCalledOnce()
  })

  it('hides the restart button when no handler is given', () => {
    render(<ErrorBanner error={new ApiError(0, 'network_error', 'Cannot reach the server')} />)
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })
})
