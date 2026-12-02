import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AuthProvider } from '../auth/AuthContext'
import { TranscriptPage } from './TranscriptPage'

describe('TranscriptPage', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo) => {
        const url = String(input)
        if (url.includes('/api/auth/me')) {
          return new Response(JSON.stringify({ username: 'demo' }), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          })
        }
        if (url.includes('/api/transcripts/t1')) {
          return new Response(
            JSON.stringify({
              id: 't1',
              companyId: 'c1',
              companyTicker: 'NEWGEN',
              companyName: 'Newgen Software',
              fiscalYear: 2025,
              fiscalQuarter: 3,
              text: 'We will hire 500 engineers.',
              createdAt: '2026-01-01T00:00:00Z',
              extractionStatus: 'EXTRACTED',
              extractionError: null,
              promises: [
                {
                  id: 'p1',
                  statement: 'Hire 500 engineers.',
                  category: 'hiring',
                  importance: 'HIGH',
                  timeframe: 'this year',
                  status: 'OPEN',
                  assessment: 'Unassessed',
                },
              ],
            }),
            { status: 200, headers: { 'Content-Type': 'application/json' } },
          )
        }
        return new Response('not found', { status: 404 })
      }),
    )
  })

  it('shows the stored transcript and its extracted promise', async () => {
    render(
      <MemoryRouter initialEntries={['/transcripts/t1']}>
        <AuthProvider>
          <Routes>
            <Route path="/transcripts/:transcriptId" element={<TranscriptPage />} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    )

    expect(await screen.findByRole('heading', { name: 'FY2025 Q3' })).toBeInTheDocument()
    expect(screen.getByText('Extracted')).toBeInTheDocument()
    expect(screen.queryByText('We will hire 500 engineers.')).not.toBeInTheDocument()

    const user = userEvent.setup()
    await user.click(screen.getByRole('button', { name: 'View Transcript' }))
    expect(screen.getByText('We will hire 500 engineers.')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Hire 500 engineers/ })).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Promises' }))
    expect(screen.getByRole('link', { name: /Hire 500 engineers/ })).toHaveAttribute(
      'href',
      '/promises/p1',
    )
    expect(screen.getByText('Unassessed')).toBeInTheDocument()
  })
})