import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AuthProvider } from '../auth/AuthContext'
import { CompanyPage } from './CompanyPage'

describe('CompanyPage', () => {
  beforeEach(() => {
    let accepted = false
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo, init?: RequestInit) => {
        const url = String(input)
        const method = init?.method ?? 'GET'
        if (url.includes('/api/auth/me')) {
          return json({ username: 'demo' })
        }
        if (url.includes('/api/auth/csrf')) {
          return json({ token: 'csrf-token', headerName: 'X-XSRF-TOKEN' })
        }
        if (url.includes('/api/transcripts/t1/extract') && method === 'POST') {
          accepted = true
          return json({ transcriptId: 't1', promiseCount: 1, promises: [] })
        }
        if (url.includes('/api/transcripts/t1')) {
          return json({ text: 'Management discussed hiring plans for the year.' })
        }
        if (url.includes('/api/companies/c1/promises')) {
          return json(
            accepted
              ? [
                  {
                    id: 'p1',
                    statement: 'Hire 500 engineers.',
                    category: 'hiring',
                    lifecycleStatus: 'OPEN',
                    status: 'OPEN',
                    transcriptId: 't1',
                    fiscalYear: 2026,
                    fiscalQuarter: 1,
                  },
                ]
              : [],
          )
        }
        if (url.includes('/api/companies/c1/developments')) {
          return json([])
        }
        if (url.includes('/api/companies/c1/assessments')) {
          return json([])
        }
        if (url.includes('/api/companies/c1')) {
          return json({
            id: 'c1',
            name: 'Coforge',
            ticker: 'COFORGE',
            quarters: [
              {
                fiscalYear: 2026,
                fiscalQuarter: 1,
                transcriptId: 't1',
                extractionStatus: accepted ? 'EXTRACTED' : 'NOT_EXTRACTED',
                extractionError: null,
                promises: accepted
                  ? [
                      {
                        id: 'p1',
                        statement: 'Hire 500 engineers.',
                        category: 'hiring',
                        importance: 'HIGH',
                        timeframe: 'this year',
                        status: 'OPEN',
                        assessment: 'Unassessed',
                      },
                    ]
                  : [],
              },
            ],
          })
        }
        return new Response('not found', { status: 404 })
      }),
    )
  })

  it('keeps transcript and promises separate and holds Pending until refresh', async () => {
    const user = userEvent.setup()
    render(
      <MemoryRouter initialEntries={['/companies/c1']}>
        <AuthProvider>
          <Routes>
            <Route path="/companies/:companyId" element={<CompanyPage />} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    )

    expect(await screen.findByRole('heading', { name: 'FY2026 Q1' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'View Transcript' })).toHaveAttribute('aria-expanded', 'false')
    expect(screen.getByRole('button', { name: 'Promises' })).toHaveAttribute('aria-expanded', 'false')
    expect(screen.getByText('Not extracted')).toBeInTheDocument()
    expect(screen.queryByText('Hire 500 engineers.')).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'View Transcript' }))
    expect(await screen.findByText('Management discussed hiring plans for the year.')).toBeInTheDocument()
    expect(screen.queryByText('Hire 500 engineers.')).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Extract' }))
    expect(await screen.findByText('Pending')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Extract' })).not.toBeInTheDocument()
    expect(screen.queryByText('Hire 500 engineers.')).not.toBeInTheDocument()

    const companyLoads = () =>
      vi.mocked(fetch).mock.calls.filter((call) => {
        const url = String(call[0])
        return url.endsWith('/api/companies/c1') || url.includes('/api/companies/c1?')
      })
    expect(companyLoads()).toHaveLength(1)

    await user.click(screen.getByRole('button', { name: 'Refresh' }))
    expect(await screen.findByText('Extracted')).toBeInTheDocument()
    expect(companyLoads()).toHaveLength(2)

    await user.click(screen.getByRole('button', { name: 'Promises' }))
    const promiseLinks = screen.getAllByRole('link', { name: /Hire 500 engineers/ })
    expect(promiseLinks.length).toBeGreaterThan(0)
    for (const link of promiseLinks) {
      expect(link).toHaveAttribute('href', '/promises/p1')
    }
    expect(screen.getAllByText('Unassessed').length).toBeGreaterThan(0)
    expect(await screen.findByRole('heading', { name: 'Company developments' })).toBeInTheDocument()
    expect(screen.getByText('No company developments')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Quarterly company assessment' })).toBeInTheDocument()
    expect(screen.getByText('No quarterly assessment')).toBeInTheDocument()
  })
})

function json(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}
