import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import Filters from './Filters.jsx'

const FACETS = { tenants: ['mz', 'pb'], locales: ['en_IN'], modules: ['pgr'] }
const EMPTY = { tenant: '', locale: '', module: '' }

describe('Filters', () => {
  it('renders one dropdown per filter with an "All" option plus the facet values', () => {
    render(<Filters facets={FACETS} value={EMPTY} onChange={() => {}} />)
    const tenant = screen.getByLabelText('Tenant')
    expect([...tenant.options].map((o) => o.textContent)).toEqual(['All', 'mz', 'pb'])
    expect(screen.getByLabelText('Locale')).toBeInTheDocument()
    expect(screen.getByLabelText('Module')).toBeInTheDocument()
  })

  it('reports the full filter object when one dropdown changes', async () => {
    const onChange = vi.fn()
    render(<Filters facets={FACETS} value={{ ...EMPTY, locale: 'en_IN' }} onChange={onChange} />)
    await userEvent.selectOptions(screen.getByLabelText('Tenant'), 'pb')
    expect(onChange).toHaveBeenCalledWith({ tenant: 'pb', locale: 'en_IN', module: '' })
  })

  it('renders while facets are still loading', () => {
    render(<Filters facets={null} value={EMPTY} onChange={() => {}} />)
    expect(screen.getByLabelText('Tenant').options).toHaveLength(1)
  })
})
