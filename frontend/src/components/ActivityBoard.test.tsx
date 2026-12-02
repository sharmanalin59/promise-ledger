import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ActivityBoard } from './ActivityBoard'

const run = {
  id: 'run-completed',
  companyId: 'c1',
  transcriptId: 't1',
  extractionRunId: null,
  fiscalYear: 2026,
  fiscalQuarter: 1,
  triggerReason: 'TRANSCRIPT_EXTRACTED',
  status: 'COMPLETED',
  errorDetail: null,
  startedAt: '2026-12-02T10:00:00Z',
  finishedAt: '2026-12-02T10:00:02Z',
  statementsConsidered: 2,
  candidatesRetrieved: 3,
  acceptedCount: 1,
  unrelatedCount: 0,
  uncertainCount: 1,
  createdCount: 1,
  skippedCount: 0,
  failureCount: 0,
  scans: [{ direction: 'BACKWARD', transcriptId: 't1', fiscalYear: 2026, fiscalQuarter: 1 }],
  decisions: [
    {
      kind: 'PROMISE',
      statementReferenceId: 'statement-1',
      outcome: 'ACCEPTED',
      targetId: 'promise-1',
      candidateCount: 2,
      reason: 'Same commitment.',
      fiscalYear: 2026,
      fiscalQuarter: 1,
    },
  ],
  searchSummary: 'tasks=1 relationships=0 updateLinks=0 progressLinks=0 failures=0',
}

describe('ActivityBoard', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo, init?: RequestInit) => {
        const url = String(input)
        const method = init?.method ?? 'GET'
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
                extractionStatus: 'EXTRACTED',
                extractionError: null,
                promises: [],
              },
            ],
          })
        }
        if (url.endsWith('/api/companies')) {
          return json([{ id: 'c1', name: 'Coforge', ticker: 'COFORGE' }])
        }
        if (url.includes('/api/transcripts/t1/reconciliation-runs')) {
          return json([run])
        }
        if (url.includes('/api/reconciliation-runs/run-completed') && method === 'GET') {
          return json(run)
        }
        if (url.includes('/api/transcripts/t1/reconcile') && method === 'POST') {
          return json({ ...run, id: 'run-retry', status: 'COMPLETED' })
        }
        return new Response('not found', { status: 404 })
      }),
    )
  })

  it('shows stored runs and refreshes the selected run without posting', async () => {
    const user = userEvent.setup()
    render(
      <MemoryRouter>
        <ActivityBoard companyId="c1" />
      </MemoryRouter>,
    )

    expect(await screen.findByRole('button', { name: 'run-comp' })).toBeInTheDocument()
    expect(screen.getByText('TRANSCRIPT_EXTRACTED')).toBeInTheDocument()

    await user.selectOptions(screen.getByLabelText('Filter by status'), 'COMPLETED')
    expect(screen.getByText('1 matching runs')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'run-comp' }))
    expect(await screen.findByText('statement-1')).toBeInTheDocument()
    expect(screen.getByText('Same commitment.')).toBeInTheDocument()

    const postsBefore = postCount()
    await user.click(screen.getByRole('button', { name: 'Refresh' }))
    expect(await screen.findByText('statement-1')).toBeInTheDocument()
    expect(postCount()).toBe(postsBefore)
  })
})

function postCount() {
  return vi.mocked(fetch).mock.calls.filter((call) => (call[1]?.method ?? 'GET') === 'POST').length
}

function json(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}
