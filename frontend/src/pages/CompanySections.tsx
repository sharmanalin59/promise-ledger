import { useEffect, useMemo, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { apiGet } from '../api/client'
import type { CompanyLedger, CompanyPromiseRow } from '../api/types'
import { AppShell } from '../components/AppShell'
import { CompanyDevelopments } from '../components/CompanyDevelopments'
import { StatePanel } from '../components/StatePanel'
import { StatusLabel } from '../components/StatusLabel'
import { TranscriptQuarter } from '../components/TranscriptQuarter'

function useLedger(companyId: string | undefined) {
  const [ledger, setLedger] = useState<CompanyLedger | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!companyId) {
      return
    }
    let cancelled = false
    setLedger(null)
    setError(null)
    apiGet<CompanyLedger>(`/api/companies/${companyId}`)
      .then((data) => {
        if (!cancelled) {
          setLedger(data)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : 'Could not load company.')
        }
      })
    return () => {
      cancelled = true
    }
  }, [companyId])

  return { ledger, error }
}

export function CompanyPromisesPage() {
  const { companyId } = useParams()
  const { ledger, error } = useLedger(companyId)
  const [promises, setPromises] = useState<CompanyPromiseRow[] | null>(null)
  const [promiseError, setPromiseError] = useState<string | null>(null)
  const [query, setQuery] = useState('')
  const [status, setStatus] = useState('')

  useEffect(() => {
    if (!companyId) {
      return
    }
    let cancelled = false
    apiGet<CompanyPromiseRow[]>(`/api/companies/${companyId}/promises`)
      .then((rows) => {
        if (!cancelled) {
          setPromises(rows)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setPromiseError(err instanceof Error ? err.message : 'Could not load promises.')
          setPromises([])
        }
      })
    return () => {
      cancelled = true
    }
  }, [companyId])

  const visible = useMemo(() => {
    const needle = query.trim().toLowerCase()
    return (promises ?? []).filter((promise) => {
      if (status && promise.lifecycleStatus !== status) {
        return false
      }
      if (!needle) {
        return true
      }
      return `${promise.statement} ${promise.category ?? ''}`.toLowerCase().includes(needle)
    })
  }, [promises, query, status])

  return (
    <AppShell
      title="Promises"
      context="Company-wide historical promises"
      companyId={companyId}
      companyTicker={ledger?.ticker}
      crumbs={[
        { label: 'Companies', to: '/companies' },
        { label: ledger?.ticker ?? 'Company', to: companyId ? `/companies/${companyId}` : undefined },
        { label: 'Promises' },
      ]}
    >
      {error ? <StatePanel title="Could not load company" message={error} /> : null}
      {promiseError ? <p className="form-error">{promiseError}</p> : null}
      <div className="filter-row">
        <input aria-label="Search promises" value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search promises" />
        <select aria-label="Lifecycle" value={status} onChange={(event) => setStatus(event.target.value)}>
          <option value="">All lifecycle statuses</option>
          {[...new Set((promises ?? []).map((promise) => promise.lifecycleStatus))].map((value) => (
            <option key={value} value={value}>
              {value}
            </option>
          ))}
        </select>
        <button type="button" className="ghost" onClick={() => { setQuery(''); setStatus('') }}>
          Reset
        </button>
        <span className="muted">{visible.length}</span>
      </div>
      <p className="muted">
        The company promise list does not include importance, latest assessment, or a separate latest-activity field.
        Those values are on the promise detail.
      </p>
      {promises === null ? <StatePanel title="Loading" message="Loading the company promise record…" /> : null}
      {promises && visible.length === 0 ? <StatePanel title="No matches" message="No company-wide promises match this filter." /> : null}
      <ul className="promise-list scroll-list">
        {visible.map((promise) => (
          <li key={promise.id}>
            <Link className="promise-row" to={`/promises/${promise.id}`}>
              <div>
                <p className="promise-statement">{promise.statement}</p>
                <p className="muted">
                  Origin FY{promise.fiscalYear} Q{promise.fiscalQuarter} · {promise.lifecycleStatus}
                  {promise.category ? ` · ${promise.category}` : ''}
                </p>
              </div>
              <StatusLabel status={promise.status} />
            </Link>
          </li>
        ))}
      </ul>
    </AppShell>
  )
}

export function CompanyDevelopmentsPage() {
  const { companyId } = useParams()
  const { ledger, error } = useLedger(companyId)
  return (
    <AppShell
      title="Developments"
      context="Company-wide developments"
      companyId={companyId}
      companyTicker={ledger?.ticker}
      crumbs={[
        { label: 'Companies', to: '/companies' },
        { label: ledger?.ticker ?? 'Company', to: companyId ? `/companies/${companyId}` : undefined },
        { label: 'Developments' },
      ]}
    >
      {error ? <StatePanel title="Could not load company" message={error} /> : null}
      {companyId ? <CompanyDevelopments companyId={companyId} /> : null}
    </AppShell>
  )
}

export function CompanyTranscriptsPage() {
  const { companyId } = useParams()
  const { ledger, error } = useLedger(companyId)
  return (
    <AppShell
      title="Transcripts"
      context="Stored calls for this company"
      companyId={companyId}
      companyTicker={ledger?.ticker}
      crumbs={[
        { label: 'Companies', to: '/companies' },
        { label: ledger?.ticker ?? 'Company', to: companyId ? `/companies/${companyId}` : undefined },
        { label: 'Transcripts' },
      ]}
    >
      {error ? <StatePanel title="Could not load company" message={error} /> : null}
      {companyId ? (
        <p className="page-actions">
          <Link className="text-button" to={`/transcripts/upload?companyId=${companyId}`}>
            Upload transcript for this company
          </Link>
        </p>
      ) : null}
      {ledger && ledger.quarters.length === 0 ? (
        <StatePanel title="No transcripts yet" message="No earnings-call transcripts are stored for this company." />
      ) : null}
      {ledger
        ? ledger.quarters.map((quarter) => (
            <TranscriptQuarter
              key={quarter.transcriptId}
              companyId={ledger.id}
              transcriptId={quarter.transcriptId}
              fiscalYear={quarter.fiscalYear}
              fiscalQuarter={quarter.fiscalQuarter}
              extractionStatus={quarter.extractionStatus}
              extractionError={quarter.extractionError}
              promises={quarter.promises}
              refreshToken={0}
            />
          ))
        : null}
    </AppShell>
  )
}

export function CompanyResearchPage() {
  const { companyId } = useParams()
  const { ledger, error } = useLedger(companyId)
  return (
    <AppShell
      title="Quarterly Research"
      context="One reporting period at a time"
      companyId={companyId}
      companyTicker={ledger?.ticker}
      crumbs={[
        { label: 'Companies', to: '/companies' },
        { label: ledger?.ticker ?? 'Company', to: companyId ? `/companies/${companyId}` : undefined },
        { label: 'Quarterly Research' },
      ]}
    >
      {error ? <StatePanel title="Could not load company" message={error} /> : null}
      <p className="muted">Choose a reporting period. The quarter page is not the company-wide promise list.</p>
      {ledger && ledger.quarters.length === 0 ? (
        <StatePanel title="No quarters" message="No reporting periods are stored for this company." />
      ) : null}
      <ul className="company-list">
        {ledger?.quarters.map((quarter) => (
          <li key={quarter.transcriptId}>
            <Link className="company-row" to={`/companies/${ledger.id}/quarters/${quarter.fiscalYear}/${quarter.fiscalQuarter}`}>
              <span>
                FY{quarter.fiscalYear} Q{quarter.fiscalQuarter}
              </span>
              <StatusLabel status={quarter.extractionStatus} />
            </Link>
          </li>
        ))}
      </ul>
    </AppShell>
  )
}
