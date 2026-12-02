import { useEffect, useMemo, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { apiGet } from '../api/client'
import type { Company, QuarterWorkspace, TranscriptDetail } from '../api/types'
import { AppShell } from '../components/AppShell'
import { StatePanel } from '../components/StatePanel'
import { TranscriptQuarter } from '../components/TranscriptQuarter'

export function QuarterPage() {
  const { companyId, fiscalYear, fiscalQuarter } = useParams()
  const year = Number(fiscalYear)
  const quarter = Number(fiscalQuarter)
  const [company, setCompany] = useState<Company | null>(null)
  const [workspace, setWorkspace] = useState<QuarterWorkspace | null>(null)
  const [transcript, setTranscript] = useState<TranscriptDetail | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [query, setQuery] = useState('')
  const [refreshToken, setRefreshToken] = useState(0)

  useEffect(() => {
    if (!companyId || !Number.isInteger(year) || !Number.isInteger(quarter)) {
      return
    }
    let cancelled = false
    setError(null)
    setWorkspace(null)
    Promise.all([
      apiGet<Company[]>(`/api/companies`),
      apiGet<QuarterWorkspace>(`/api/companies/${companyId}/quarters/${year}/${quarter}`),
    ])
      .then(async ([companies, quarterView]) => {
        if (cancelled) {
          return
        }
        setCompany(companies.find((item) => item.id === companyId) ?? null)
        setWorkspace(quarterView)
        if (quarterView.transcriptId) {
          const detail = await apiGet<TranscriptDetail>(`/api/transcripts/${quarterView.transcriptId}`)
          if (!cancelled) {
            setTranscript(detail)
          }
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : 'Could not load this quarter.')
        }
      })
    return () => {
      cancelled = true
    }
  }, [companyId, quarter, year, refreshToken])

  const needle = query.trim().toLowerCase()
  const events = useMemo(
    () =>
      (workspace?.promiseEvents ?? []).filter((event) =>
        `${event.eventType} ${event.promiseStatement}`.toLowerCase().includes(needle),
      ),
    [needle, workspace],
  )
  const observations = useMemo(
    () =>
      (workspace?.observations ?? []).filter((observation) =>
        `${observation.summary} ${observation.promiseStatement}`.toLowerCase().includes(needle),
      ),
    [needle, workspace],
  )
  const ticker = company?.ticker ?? 'Company'
  const period = `FY${year} Q${quarter}`

  return (
    <AppShell
      title={`${ticker} ${period}`}
      context="Quarterly research"
      companyId={companyId}
      companyTicker={company?.ticker}
      crumbs={[
        { label: 'Companies', to: '/companies' },
        { label: ticker, to: companyId ? `/companies/${companyId}` : undefined },
        { label: period },
      ]}
    >
      <p className="page-actions">
        <button type="button" className="text-button" onClick={() => setRefreshToken((token) => token + 1)}>
          Refresh
        </button>
      </p>
      {error ? <StatePanel title="Could not load this quarter" message={error} /> : null}
      {!error && workspace === null ? (
        <StatePanel title="Loading" message="Loading this quarter's research record…" />
      ) : null}
      {workspace && workspace.transcriptId === null ? (
        <StatePanel
          title="No transcript"
          message="No transcript is stored for this quarter. The quarter is unavailable, not a missed promise."
        />
      ) : null}
      {workspace?.extractionStatus === 'NOT_EXTRACTED' ? (
        <StatePanel title="Not extracted" message="This transcript is stored and has not been extracted." />
      ) : null}
      {workspace?.extractionStatus === 'PENDING' ? (
        <StatePanel title="Processing" message="Extraction is in progress. Refresh after it finishes." />
      ) : null}
      {workspace?.extractionStatus === 'FAILED' ? (
        <StatePanel title="Failed" message={workspace.extractionError || 'Extraction failed.'} />
      ) : null}
      {workspace && transcript && companyId ? (
        <TranscriptQuarter
          companyId={companyId}
          transcriptId={transcript.id}
          fiscalYear={year}
          fiscalQuarter={quarter}
          extractionStatus={transcript.extractionStatus}
          extractionError={transcript.extractionError}
          promises={transcript.promises}
          transcriptText={transcript.text}
          refreshToken={refreshToken}
        />
      ) : null}
      {workspace ? (
        <>
          <div className="filter-row">
            <input
              aria-label="Search this quarter"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              placeholder="Search this quarter"
            />
            <button type="button" className="text-button" onClick={() => setQuery('')}>
              Reset
            </button>
          </div>
          <section className="ledger-section">
            <h2>Promises created, reaffirmed, or revised</h2>
            <p className="muted">{events.length} in this quarter</p>
            {workspace.extractionStatus === 'EXTRACTED' && events.length === 0 ? (
              <StatePanel title="Completed with no promise events" message="Extraction finished and this quarter has no created, reaffirmed, or revised promise events." />
            ) : null}
            <ul className="scroll-list">
              {events.map((event) => (
                <li key={event.id} className="history-card">
                  <p className="label-chip">{event.eventType}</p>
                  <Link to={`/promises/${event.promiseId}`}>{event.promiseStatement}</Link>
                  {event.newTerms ? <p>{event.newTerms}</p> : null}
                </li>
              ))}
            </ul>
          </section>
          <section className="ledger-section">
            <h2>Promise Progress reported this quarter</h2>
            <p className="muted">
              {observations.length} observations. The same observation also appears on the promise timeline.
            </p>
            {observations.length === 0 ? (
              <p className="muted">No progress observation was reported in this quarter.</p>
            ) : (
              <ul className="scroll-list">
                {observations.map((observation) => (
                  <li key={observation.id} className="history-card">
                    <Link to={`/promises/${observation.promiseId}`}>{observation.promiseStatement}</Link>
                    <p>{observation.summary}</p>
                  </li>
                ))}
              </ul>
            )}
          </section>
          <section className="ledger-section">
            <h2>Developments in this quarter</h2>
            {workspace.developments.length === 0 ? (
              <p className="muted">No development was created or updated in this quarter.</p>
            ) : (
              <ul className="scroll-list">
                {workspace.developments.map((development) => (
                  <li key={development.id}>
                    <Link to={`/companies/${companyId}/developments/${development.id}`}>
                      {development.description}
                    </Link>
                  </li>
                ))}
              </ul>
            )}
          </section>
          <section className="ledger-section">
            <h2>Quarterly company assessment</h2>
            {workspace.assessments.length === 0 ? (
              <StatePanel
                title="Not run"
                message="No quarterly company assessment has been generated for this period. Annual assessment is not part of this screen."
              />
            ) : (
              workspace.assessments.map((assessment) => (
                <article key={assessment.id} className="history-card">
                  <p className="label-chip">Version {assessment.version}</p>
                  {assessment.generatedAt ? <p className="muted">Generated {assessment.generatedAt}</p> : null}
                  {assessment.regenerationReason ? <p>{assessment.regenerationReason}</p> : null}
                  {assessment.insufficientEvidence ? (
                    <p className="label-chip label-chip-warn">Insufficient evidence</p>
                  ) : null}
                  <p>{assessment.summary}</p>
                  {assessment.inputs && assessment.inputs.length > 0 ? (
                    <p className="muted">
                      Recorded input scope: {assessment.inputs.map((input) => `${input.inputType} ${input.inputId}`).join('; ')}
                    </p>
                  ) : (
                    <p className="muted">No input rows were recorded for this version.</p>
                  )}
                </article>
              ))
            )}
          </section>
        </>
      ) : null}
    </AppShell>
  )
}
