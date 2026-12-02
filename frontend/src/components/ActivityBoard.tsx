import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { apiGet, apiMutate } from '../api/client'
import type { Company, CompanyLedger, ReconciliationRun } from '../api/types'
import { StatusLabel } from './StatusLabel'
import { StatePanel } from './StatePanel'

type Row = ReconciliationRun & {
  companyName: string
  companyTicker: string
}

type Props = {
  companyId?: string
}

function durationLabel(run: ReconciliationRun): string {
  if (!run.startedAt || !run.finishedAt) {
    return 'Not recorded'
  }
  const ms = new Date(run.finishedAt).getTime() - new Date(run.startedAt).getTime()
  if (!Number.isFinite(ms) || ms < 0) {
    return 'Not recorded'
  }
  return `${ms} ms`
}

function targetHref(companyId: string, decision: ReconciliationRun['decisions'][number]): string | null {
  if (!decision.targetId) {
    return null
  }
  if (decision.kind === 'DEVELOPMENT') {
    return `/companies/${companyId}/developments/${decision.targetId}`
  }
  if (decision.kind === 'PROMISE') {
    return `/promises/${decision.targetId}`
  }
  return null
}

export function ActivityBoard({ companyId }: Props) {
  const [params, setParams] = useSearchParams()
  const [rows, setRows] = useState<Row[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [selected, setSelected] = useState<ReconciliationRun | null>(null)
  const [detailError, setDetailError] = useState<string | null>(null)
  const [refreshing, setRefreshing] = useState(false)
  const [retrying, setRetrying] = useState(false)
  const [retryMessage, setRetryMessage] = useState<string | null>(null)
  const [companyFilter, setCompanyFilter] = useState(companyId ?? '')
  const [periodFilter, setPeriodFilter] = useState('')
  const [statusFilter, setStatusFilter] = useState('')
  const [runFilter, setRunFilter] = useState('')
  const [fromDate, setFromDate] = useState('')
  const [toDate, setToDate] = useState('')
  const selectedId = params.get('run')

  const load = useCallback(async () => {
    setError(null)
    const companies = await apiGet<Company[]>('/api/companies')
    const scoped = companyId ? companies.filter((company) => company.id === companyId) : companies
    const collected: Row[] = []
    await Promise.all(
      scoped.map(async (company) => {
        const ledger = await apiGet<CompanyLedger>(`/api/companies/${company.id}`)
        await Promise.all(
          ledger.quarters.map(async (quarter) => {
            const runs = await apiGet<ReconciliationRun[]>(
              `/api/transcripts/${quarter.transcriptId}/reconciliation-runs`,
            )
            for (const run of runs) {
              collected.push({ ...run, companyName: company.name, companyTicker: company.ticker })
            }
          }),
        )
      }),
    )
    collected.sort((left, right) => (right.startedAt ?? '').localeCompare(left.startedAt ?? ''))
    setRows(collected)
  }, [companyId])

  useEffect(() => {
    let cancelled = false
    setRows(null)
    load().catch((err: unknown) => {
      if (!cancelled) {
        setError(err instanceof Error ? err.message : 'Could not load reconciliation activity.')
        setRows([])
      }
    })
    return () => {
      cancelled = true
    }
  }, [load])

  useEffect(() => {
    if (!selectedId) {
      setSelected(null)
      return
    }
    let cancelled = false
    setDetailError(null)
    apiGet<ReconciliationRun>(`/api/reconciliation-runs/${selectedId}`)
      .then((run) => {
        if (!cancelled) {
          setSelected(run)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setSelected(null)
          setDetailError(err instanceof Error ? err.message : 'Could not load this run.')
        }
      })
    return () => {
      cancelled = true
    }
  }, [selectedId])

  const visible = useMemo(() => {
    return (rows ?? []).filter((run) => {
      if (companyFilter && run.companyId !== companyFilter) {
        return false
      }
      if (periodFilter && `FY${run.fiscalYear} Q${run.fiscalQuarter}` !== periodFilter) {
        return false
      }
      if (statusFilter && run.status !== statusFilter) {
        return false
      }
      if (runFilter && !run.id.toLowerCase().includes(runFilter.trim().toLowerCase())) {
        return false
      }
      const day = run.startedAt?.slice(0, 10)
      if (fromDate && (!day || day < fromDate)) {
        return false
      }
      if (toDate && (!day || day > toDate)) {
        return false
      }
      return true
    })
  }, [companyFilter, fromDate, periodFilter, rows, runFilter, statusFilter, toDate])

  const companies = useMemo(() => {
    const seen = new Map<string, string>()
    for (const run of rows ?? []) {
      seen.set(run.companyId, `${run.companyName} (${run.companyTicker})`)
    }
    return [...seen.entries()]
  }, [rows])

  const periods = useMemo(() => {
    return [...new Set((rows ?? []).map((run) => `FY${run.fiscalYear} Q${run.fiscalQuarter}`))]
  }, [rows])

  async function refreshSelected() {
    if (!selectedId) {
      return
    }
    setRefreshing(true)
    setDetailError(null)
    try {
      const run = await apiGet<ReconciliationRun>(`/api/reconciliation-runs/${selectedId}`)
      setSelected(run)
    } catch (err) {
      setDetailError(err instanceof Error ? err.message : 'Could not refresh this run.')
    } finally {
      setRefreshing(false)
    }
  }

  async function retrySelected() {
    if (!selected) {
      return
    }
    setRetrying(true)
    setRetryMessage(null)
    setDetailError(null)
    try {
      const run = await apiMutate<ReconciliationRun>(`/api/transcripts/${selected.transcriptId}/reconcile`, 'POST')
      if (!run) {
        setDetailError('The server accepted the retry without returning a run.')
        return
      }
      setRetryMessage(`Retry accepted. New run ${run.id} is ${run.status}.`)
      setSelected(run)
      setParams({ run: run.id })
      await load()
    } catch (err) {
      setDetailError(err instanceof Error ? err.message : 'Retry was not accepted.')
    } finally {
      setRetrying(false)
    }
  }

  return (
    <div>
      <p className="muted">
        {companyId
          ? 'Reconciliation runs for this company. Counts come from the stored runs.'
          : 'Reconciliation runs across companies. There is no single global activity endpoint, so this list is assembled from each company ledger and its transcript runs.'}
      </p>
      {error ? <StatePanel title="Could not load activity" message={error} /> : null}
      {rows === null && !error ? <StatePanel title="Loading" message="Loading reconciliation runs…" /> : null}
      {rows ? (
        <>
          <div className="filter-row">
            {companyId ? null : (
              <label>
                Company
                <select aria-label="Filter by company" value={companyFilter} onChange={(event) => setCompanyFilter(event.target.value)}>
                  <option value="">All companies</option>
                  {companies.map(([id, label]) => (
                    <option key={id} value={id}>
                      {label}
                    </option>
                  ))}
                </select>
              </label>
            )}
            <label>
              Period
              <select aria-label="Filter by period" value={periodFilter} onChange={(event) => setPeriodFilter(event.target.value)}>
                <option value="">All periods</option>
                {periods.map((period) => (
                  <option key={period} value={period}>
                    {period}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Status
              <select aria-label="Filter by status" value={statusFilter} onChange={(event) => setStatusFilter(event.target.value)}>
                <option value="">All statuses</option>
                {[...new Set((rows ?? []).map((run) => run.status))].map((status) => (
                  <option key={status} value={status}>
                    {status}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Run ID
              <input aria-label="Filter by run ID" value={runFilter} onChange={(event) => setRunFilter(event.target.value)} />
            </label>
            <label>
              From
              <input aria-label="From date" type="date" value={fromDate} onChange={(event) => setFromDate(event.target.value)} />
            </label>
            <label>
              To
              <input aria-label="To date" type="date" value={toDate} onChange={(event) => setToDate(event.target.value)} />
            </label>
            <button
              type="button"
              className="ghost"
              onClick={() => {
                setCompanyFilter(companyId ?? '')
                setPeriodFilter('')
                setStatusFilter('')
                setRunFilter('')
                setFromDate('')
                setToDate('')
              }}
            >
              Reset
            </button>
          </div>
          <p className="muted">{visible.length} matching runs</p>
          {visible.length === 0 ? (
            <StatePanel title="No runs" message="No reconciliation runs match this scope." />
          ) : (
            <div className="table-scroll">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Run</th>
                    <th>Company</th>
                    <th>Period</th>
                    <th>Trigger</th>
                    <th>Status</th>
                    <th>Started</th>
                    <th>Duration</th>
                    <th>Statements</th>
                    <th>Accepted</th>
                    <th>Uncertain</th>
                    <th>Failures</th>
                  </tr>
                </thead>
                <tbody>
                  {visible.map((run) => (
                    <tr key={run.id}>
                      <td>
                        <button type="button" className="disclosure-toggle" onClick={() => setParams({ run: run.id })}>
                          {run.id.slice(0, 8)}
                        </button>
                      </td>
                      <td>
                        <Link to={`/companies/${run.companyId}`}>{run.companyTicker}</Link>
                      </td>
                      <td>
                        <Link to={`/companies/${run.companyId}/quarters/${run.fiscalYear}/${run.fiscalQuarter}`}>
                          FY{run.fiscalYear} Q{run.fiscalQuarter}
                        </Link>
                      </td>
                      <td>{run.triggerReason}</td>
                      <td>
                        <StatusLabel status={run.status} />
                      </td>
                      <td>{run.startedAt ?? 'Not recorded'}</td>
                      <td>{durationLabel(run)}</td>
                      <td>{run.statementsConsidered}</td>
                      <td>{run.acceptedCount}</td>
                      <td>{run.uncertainCount}</td>
                      <td>{run.failureCount}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </>
      ) : null}
      {detailError ? <p className="form-error">{detailError}</p> : null}
      {selected ? (
        <article className="history-card">
          <h2>Run {selected.id}</h2>
          <p className="page-actions">
            <button type="button" className="ghost" onClick={() => void refreshSelected()} disabled={refreshing}>
              {refreshing ? 'Refreshing…' : 'Refresh'}
            </button>
            <button type="button" className="text-button" onClick={() => void retrySelected()} disabled={retrying}>
              {retrying ? 'Retrying…' : 'Retry reconciliation'}
            </button>
            <Link to={`/transcripts/${selected.transcriptId}`}>Open transcript</Link>
          </p>
          {retryMessage ? <p>{retryMessage}</p> : null}
          <dl className="meta-grid">
            <div>
              <dt>Status</dt>
              <dd>
                <StatusLabel status={selected.status} />
              </dd>
            </div>
            <div>
              <dt>Trigger</dt>
              <dd>{selected.triggerReason}</dd>
            </div>
            <div>
              <dt>Duration</dt>
              <dd>{durationLabel(selected)}</dd>
            </div>
            <div>
              <dt>Finished</dt>
              <dd>{selected.finishedAt ?? 'Not recorded'}</dd>
            </div>
          </dl>
          {selected.errorDetail ? <p className="form-error">{selected.errorDetail}</p> : null}
          {selected.searchSummary ? <p>Search summary: {selected.searchSummary}</p> : null}
          <p className="muted">
            Considered {selected.statementsConsidered}, candidates {selected.candidatesRetrieved}, accepted{' '}
            {selected.acceptedCount}, unrelated {selected.unrelatedCount}, uncertain {selected.uncertainCount}, created{' '}
            {selected.createdCount}, skipped {selected.skippedCount}, failures {selected.failureCount}.
          </p>
          <h3>Passes</h3>
          {selected.scans.length === 0 ? <p className="muted">No scan rows were stored.</p> : null}
          <ul>
            {selected.scans.map((scan) => (
              <li key={`${scan.direction}-${scan.transcriptId}`}>
                {scan.direction} · FY{scan.fiscalYear} Q{scan.fiscalQuarter} ·{' '}
                <Link to={`/transcripts/${scan.transcriptId}`}>{scan.transcriptId}</Link>
              </li>
            ))}
          </ul>
          <h3>Statement decisions</h3>
          <p className="muted">
            Each row is a stored decision. The run API returns the statement id, outcome, candidate count, target id,
            and reason. It does not return the quote, speaker, confidence, or relationship type.
          </p>
          {selected.decisions.length === 0 ? <p className="muted">No statement decisions were stored.</p> : null}
          <div className="table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Kind</th>
                  <th>Statement</th>
                  <th>Period</th>
                  <th>Outcome</th>
                  <th>Candidates</th>
                  <th>Target</th>
                  <th>Reason</th>
                </tr>
              </thead>
              <tbody>
                {selected.decisions.map((decision) => {
                  const href = targetHref(selected.companyId, decision)
                  return (
                    <tr key={`${decision.kind}-${decision.statementReferenceId}`}>
                      <td>{decision.kind}</td>
                      <td>{decision.statementReferenceId}</td>
                      <td>
                        FY{decision.fiscalYear} Q{decision.fiscalQuarter}
                      </td>
                      <td>
                        <StatusLabel status={decision.outcome} />
                      </td>
                      <td>{decision.candidateCount}</td>
                      <td>{href ? <Link to={href}>{decision.targetId}</Link> : (decision.targetId ?? 'None')}</td>
                      <td>{decision.reason ?? 'None recorded'}</td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        </article>
      ) : null}
    </div>
  )
}
