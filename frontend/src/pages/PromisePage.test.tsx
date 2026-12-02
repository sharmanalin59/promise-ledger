import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AuthProvider } from '../auth/AuthContext'
import { PromisePage } from './PromisePage'

const detail = {
  id: 'p1',
  statement: 'Hire 400 engineers by March 2027.',
  sourceQuote: 'We plan to hire engineers.',
  category: 'hiring',
  importance: 'HIGH',
  timeframe: 'FY27',
  status: 'OPEN',
  assessment: 'Unassessed',
  lifecycleStatus: 'OPEN',
  speaker: null,
  company: { id: 'c1', name: 'KPIT', ticker: 'KPITTECH' },
  transcript: { id: 't1', fiscalYear: 2104, fiscalQuarter: 1 },
  evidence: [],
  events: [
    {
      id: 'e1',
      eventType: 'REVISED',
      previousTerms: 'Hire 500 engineers by March 2027.',
      newTerms: 'Hire 400 engineers by March 2027.',
      reason: null,
      occurredAt: '2104-02-01T00:00:00Z',
      quotes: [
        {
          statementReferenceId: 's1',
          exactQuote: 'Only 200 engineers have been hired.',
          transcriptId: 't1',
          fiscalYear: 2104,
          fiscalQuarter: 1,
        },
      ],
    },
  ],
  observations: [],
  assessments: [
    {
      id: 'a1',
      periodStart: '2104-01-01',
      periodEnd: '2104-03-31',
      version: 1,
      progress: 'INSUFFICIENT_EVIDENCE',
      outcome: 'UNDETERMINED',
      lifecycleStatus: 'ACTIVE',
      explanation: 'No progress evidence is recorded for this quarter.',
      interpretation: null,
      attribution: null,
      uncertainty: 'A missing update is not treated as a miss.',
      insufficientEvidence: true,
      quotes: [],
    },
  ],
}

describe('PromisePage', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo) => {
        const url = String(input)
        if (url.includes('/api/auth/me')) {
          return json({ username: 'demo' })
        }
        if (url.includes('/api/auth/csrf')) {
          return json({ token: 'csrf-token', headerName: 'X-XSRF-TOKEN' })
        }
        if (url.includes('/api/feedback')) {
          return json([])
        }
        if (url.includes('/api/assessment-overrides')) {
          return json([])
        }
        if (url.includes('/api/promises/p1')) {
          return json(detail)
        }
        return new Response('not found', { status: 404 })
      }),
    )
  })

  it('keeps lifecycle, progress, and the AI assessment separate', async () => {
    render(
      <MemoryRouter initialEntries={['/promises/p1']}>
        <AuthProvider>
          <Routes>
            <Route path="/promises/:promiseId" element={<PromisePage />} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    )

    expect(await screen.findByRole('heading', { name: 'Current terms' })).toBeInTheDocument()
    expect(screen.getByText('Hire 400 engineers by March 2027.')).toBeInTheDocument()
    expect(screen.getAllByText('OPEN').length).toBeGreaterThan(0)
    expect(screen.getByText('ACTIVE')).toBeInTheDocument()
    expect(screen.getByText('Record status')).toBeInTheDocument()
    expect(screen.getByText('Unassessed')).toBeInTheDocument()
    expect(screen.getByText('AI-generated assessment · version 1')).toBeInTheDocument()
    expect(screen.getByText('Insufficient evidence')).toBeInTheDocument()
    expect(screen.getByText('INSUFFICIENT_EVIDENCE')).toBeInTheDocument()
    expect(screen.getByText('UNDETERMINED')).toBeInTheDocument()
    expect(screen.getByText('Only 200 engineers have been hired.')).toBeInTheDocument()
    const sourceLinks = screen.getAllByRole('link', { name: 'FY2104 Q1' })
    expect(sourceLinks.every((link) => link.getAttribute('href') === '/transcripts/t1')).toBe(true)
    expect(screen.getAllByRole('heading', { name: 'Analyst feedback' }).length).toBeGreaterThan(0)
    expect(screen.getAllByText(/not a verified company fact/).length).toBeGreaterThan(0)
  })

  it('shows an error when the promise cannot be loaded', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo) => {
        const url = String(input)
        if (url.includes('/api/auth/me')) {
          return json({ username: 'demo' })
        }
        return new Response(JSON.stringify({ detail: 'Promise missing.' }), {
          status: 404,
          headers: { 'Content-Type': 'application/json' },
        })
      }),
    )
    render(
      <MemoryRouter initialEntries={['/promises/missing']}>
        <AuthProvider>
          <Routes>
            <Route path="/promises/:promiseId" element={<PromisePage />} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    )
    expect(await screen.findByText('Promise missing.')).toBeInTheDocument()
  })
})

describe('Company developments without a promise', () => {
  it('shows the development and an insufficient company assessment', async () => {
    const user = userEvent.setup()
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo, init?: RequestInit) => {
        const url = String(input)
        if (url.includes('/api/auth/me')) {
          return json({ username: 'demo' })
        }
        if (url.includes('/api/auth/csrf')) {
          return json({ token: 'csrf-token', headerName: 'X-XSRF-TOKEN' })
        }
        if (url.includes('/api/feedback') && (init?.method ?? 'GET') === 'GET') {
          return json([])
        }
        if (url.includes('/api/assessment-overrides') && (init?.method ?? 'GET') === 'GET') {
          return json([])
        }
        if (url.includes('/api/companies/c1/promises')) {
          return json([])
        }
        if (url.includes('/api/companies/c1/developments')) {
          return json([
            {
              id: 'd1',
              developmentType: 'CAPACITY',
              status: 'ONGOING',
              description: 'A delivery center was approved in Pune.',
              attribution: 'REPORTED',
              firstReportedDate: '2104-01-01',
              updates: [
                {
                  id: 'u1',
                  reportedAt: '2104-02-01T00:00:00Z',
                  summary: 'The Pune center opened this month.',
                  attribution: 'REPORTED',
                  quotes: [
                    {
                      statementReferenceId: 's2',
                      exactQuote: 'The Pune center opened this month.',
                      transcriptId: 't9',
                      fiscalYear: 2104,
                      fiscalQuarter: 1,
                    },
                  ],
                },
              ],
              promises: [],
            },
          ])
        }
        if (url.includes('/api/companies/c1/assessments')) {
          return json([
            {
              id: 'ca1',
              assessmentType: 'QUARTERLY',
              periodStart: '2104-01-01',
              periodEnd: '2104-03-31',
              version: 1,
              summary: 'There is not enough evidence to assess this company for the quarter.',
              businessDirection: null,
              keyChanges: null,
              inferredMeaning: null,
              risks: null,
              opportunities: null,
              insufficientEvidence: true,
            },
          ])
        }
        if (url.includes('/api/companies/c1')) {
          return json({
            id: 'c1',
            name: 'Newgen',
            ticker: 'NEWGEN',
            quarters: [],
          })
        }
        return new Response('not found', { status: 404 })
      }),
    )
    const { CompanyPage } = await import('./CompanyPage')
    render(
      <MemoryRouter initialEntries={['/companies/c1']}>
        <AuthProvider>
          <Routes>
            <Route path="/companies/:companyId" element={<CompanyPage />} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    )
    expect(await screen.findByText('A delivery center was approved in Pune.')).toBeInTheDocument()
    expect(screen.getByText('No related promise.')).toBeInTheDocument()
    expect(screen.getAllByText('The Pune center opened this month.').length).toBeGreaterThan(0)
    expect(
      screen.getAllByRole('link', { name: 'FY2104 Q1' }).some((link) => link.getAttribute('href') === '/transcripts/t9'),
    ).toBe(true)
    expect(screen.getAllByText('Insufficient evidence').length).toBeGreaterThan(0)
    expect(
      screen.getByText('There is not enough evidence to assess this company for the quarter.'),
    ).toBeInTheDocument()
    await user.click(screen.getByRole('link', { name: 'Company developments' }))
    expect(screen.getByRole('heading', { name: 'Company developments' })).toBeInTheDocument()
  })
})

function json(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}
