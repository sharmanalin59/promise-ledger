import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { apiGet } from '../api/client'
import type { CompanyLedger, CompanyPromiseRow } from '../api/types'
import { AppShell } from '../components/AppShell'
import { StatePanel } from '../components/StatePanel'
import { TranscriptQuarter } from '../components/TranscriptQuarter'
import { CompanyAssessments } from '../components/CompanyAssessments'
import { CompanyDevelopments } from '../components/CompanyDevelopments'

export function CompanyPage() {
  const { companyId } = useParams()
  const [ledger, setLedger] = useState<CompanyLedger | null>(null)
  const [promises, setPromises] = useState<CompanyPromiseRow[] | null>(null)
  const [promiseError, setPromiseError] = useState<string | null>(null)
  const [promiseQuery, setPromiseQuery] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [refreshError, setRefreshError] = useState<string | null>(null)
  const [refreshing, setRefreshing] = useState(false)
  const [refreshToken, setRefreshToken] = useState(0)

  const load = useCallback(
    async (kind: 'initial' | 'refresh') => {
      if (!companyId) {
        return
      }
      if (kind === 'initial') {
        setLedger(null)
        setError(null)
      } else {
        setRefreshing(true)
      }
      setRefreshError(null)
      setPromiseError(null)
      try {
        const data = await apiGet<CompanyLedger>(`/api/companies/${companyId}`)
        setLedger(data)
        try {
          const rows = await apiGet<CompanyPromiseRow[]>(`/api/companies/${companyId}/promises`)
          setPromises(rows)
        } catch (err) {
          setPromises([])
          setPromiseError(err instanceof Error ? err.message : 'Could not load the company promise record.')
        }
        if (kind === 'refresh') {
          setRefreshToken((token) => token + 1)
        }
      } catch (err) {
        const message = err instanceof Error ? err.message : 'Could not load company.'
        if (kind === 'refresh') {
          setRefreshError(message)
        } else {
          setError(message)
        }
      } finally {
        if (kind === 'refresh') {
          setRefreshing(false)
        }
      }
    },
    [companyId],
  )

  useEffect(() => {
    void load('initial')
  }, [load])

  const title = ledger ? `${ledger.name} · ${ledger.ticker}` : 'Company'
  const visiblePromises = useMemo(() => {
    const query = promiseQuery.trim().toLowerCase()
    const rows = promises ?? []
    if (!query) {
      return rows
    }
    return rows.filter((promise) =>
      `${promise.statement} ${promise.category ?? ''} ${promise.lifecycleStatus}`.toLowerCase().includes(query),
    )
  }, [promiseQuery, promises])

  return (
    <AppShell
      title={title}
      context={ledger ? 'Company overview' : undefined}
      companyId={companyId}
      companyTicker={ledger?.ticker}
      crumbs={[{ label: 'Companies', to: '/companies' }, { label: ledger?.ticker ?? 'Company' }]}
    >
      {ledger ? (
        <p className="page-actions">
          <button type="button" className="text-button" onClick={() => void load('refresh')} disabled={refreshing}>
            {refreshing ? 'Refreshing…' : 'Refresh'}
          </button>
          <Link className="ghost" to={`/transcripts/upload?companyId=${ledger.id}`}>
            Upload transcript
          </Link>
        </p>
      ) : null}
      {refreshError ? <p className="form-error">{refreshError}</p> : null}
      {error ? <StatePanel title="Could not load company" message={error} /> : null}
      {!error && ledger === null ? (
        <StatePanel title="Loading" message="Loading transcripts grouped by quarter…" />
      ) : null}
      {!error && ledger && ledger.quarters.length === 0 ? (
        <StatePanel
          title="No transcripts yet"
          message="No earnings-call transcripts are available for this company. Missing quarters are unavailable, not missed promises."
        />
      ) : null}
      {!error && ledger ? (
        <nav className="section-nav" aria-label="Company sections">
          <a href="#transcripts">Transcripts</a>
          <a href="#promises">Promises</a>
          <a href="#developments">Company developments</a>
          <a href="#assessment">Quarterly assessment</a>
        </nav>
      ) : null}
      <div id="transcripts">
        {!error && ledger
          ? ledger.quarters.map((quarter) => (
              <div key={quarter.transcriptId}>
                <p>
                  <Link to={`/companies/${ledger.id}/quarters/${quarter.fiscalYear}/${quarter.fiscalQuarter}`}>
                    Open FY{quarter.fiscalYear} Q{quarter.fiscalQuarter} research
                  </Link>
                </p>
                <TranscriptQuarter
                  companyId={ledger.id}
                  transcriptId={quarter.transcriptId}
                  fiscalYear={quarter.fiscalYear}
                  fiscalQuarter={quarter.fiscalQuarter}
                  extractionStatus={quarter.extractionStatus}
                  extractionError={quarter.extractionError}
                  promises={quarter.promises}
                  refreshToken={refreshToken}
                />
              </div>
            ))
          : null}
      </div>
      {companyId && ledger && !error ? (
        <>
          <section id="promises" className="ledger-section" aria-label="Promises">
            <h2>All historical promises</h2>
            <p className="muted">
              This list is the company record. A quarter page shows only what was said in that period.
            </p>
            {promiseError ? <p className="form-error">{promiseError}</p> : null}
            <div className="filter-row">
              <input
                aria-label="Search promises"
                value={promiseQuery}
                onChange={(event) => setPromiseQuery(event.target.value)}
                placeholder="Search promises"
              />
              <button type="button" className="text-button" onClick={() => setPromiseQuery('')}>
                Reset
              </button>
              <span className="muted">{visiblePromises.length}</span>
            </div>
            {promises === null ? (
              <StatePanel title="Loading" message="Loading the company promise record…" />
            ) : null}
            {!promiseError && promises && promises.length === 0 ? (
              <StatePanel
                title="No promises"
                message="No promises are recorded for this company. A missing promise is not a missed promise."
              />
            ) : null}
            {promises && promises.length > 0 && visiblePromises.length === 0 ? (
              <StatePanel title="No matches" message="No promises match this search." />
            ) : null}
            {visiblePromises.length > 0 ? (
              <ul className="promise-list scroll-list">
                {visiblePromises.map((promise) => (
                  <li key={promise.id}>
                    <Link className="promise-row" to={`/promises/${promise.id}`}>
                      <div>
                        <p className="promise-statement">{promise.statement}</p>
                        <p className="muted">
                          FY{promise.fiscalYear} Q{promise.fiscalQuarter} · {promise.lifecycleStatus}
                        </p>
                      </div>
                    </Link>
                  </li>
                ))}
              </ul>
            ) : null}
          </section>
          <CompanyDevelopments companyId={companyId} />
          <CompanyAssessments companyId={companyId} />
        </>
      ) : null}
    </AppShell>
  )
}
