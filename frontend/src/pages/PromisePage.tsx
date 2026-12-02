import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { apiGet } from '../api/client'
import type { PromiseDetail } from '../api/types'
import { AppShell } from '../components/AppShell'
import { FeedbackPanel } from '../components/FeedbackPanel'
import { OverridePanel } from '../components/OverridePanel'
import { SourceQuotes } from '../components/SourceQuotes'
import { StatePanel } from '../components/StatePanel'
import { StatusBadge } from '../components/StatusBadge'

export function PromisePage() {
  const { promiseId } = useParams()
  const [detail, setDetail] = useState<PromiseDetail | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!promiseId) {
      return
    }
    let cancelled = false
    setDetail(null)
    setError(null)
    apiGet<PromiseDetail>(`/api/promises/${promiseId}`)
      .then((data) => {
        if (!cancelled) {
          setDetail(data)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : 'Could not load promise.')
        }
      })
    return () => {
      cancelled = true
    }
  }, [promiseId])

  return (
    <AppShell
      title={detail ? 'Promise detail' : 'Promise'}
      companyId={detail?.company.id}
      companyTicker={detail?.company.ticker}
      crumbs={
        detail
          ? [
              { label: 'Companies', to: '/companies' },
              { label: detail.company.ticker, to: `/companies/${detail.company.id}` },
              {
                label: `FY${detail.transcript.fiscalYear} Q${detail.transcript.fiscalQuarter}`,
                to: `/transcripts/${detail.transcript.id}`,
              },
              { label: 'Promise' },
            ]
          : undefined
      }
    >
      {error ? <StatePanel title="Could not load promise" message={error} /> : null}
      {!error && detail === null ? (
        <StatePanel title="Loading" message="Loading promise source and evidence…" />
      ) : null}
      {detail ? (
        <article className="promise-detail">
          <div className="promise-detail-head">
            <div>
              <p className="label-chip">Record status</p>
              <StatusBadge assessment={detail.assessment} />
            </div>
            <p className="muted">
              {detail.importance}
              {detail.category ? ` · ${detail.category}` : ''}
            </p>
          </div>
          <section>
            <h3>Current terms</h3>
            <h2 className="promise-statement-lg">{detail.statement}</h2>
          </section>
          <dl className="meta-grid">
            <div>
              <dt>Lifecycle</dt>
              <dd>{detail.lifecycleStatus ?? 'Not recorded'}</dd>
            </div>
            <div>
              <dt>Timeframe</dt>
              <dd>{detail.timeframe ?? 'Not stated in the transcript'}</dd>
            </div>
            <div>
              <dt>Speaker</dt>
              <dd>{detail.speaker ?? 'Not available in the current data model'}</dd>
            </div>
            <div>
              <dt>Stored status code</dt>
              <dd>{detail.status}</dd>
            </div>
          </dl>
          <section>
            <h3>Transcript source quote</h3>
            {detail.sourceQuote ? (
              <blockquote className="source-quote">{detail.sourceQuote}</blockquote>
            ) : (
              <p className="muted">No source quote was stored for this promise.</p>
            )}
          </section>
          {detail.timeline && detail.timeline.length > 0 ? (
            <section>
              <h3>Promise timeline</h3>
              <p className="muted">Ordered by the reporting date returned for each entry.</p>
              <ol className="history-list">
                {detail.timeline.map((item) => (
                  <li key={`${item.kind}-${item.sourceId}-${item.date}`}>
                    <p className="label-chip">
                      {item.kind === 'PROMISE_PROGRESS'
                        ? 'Promise Progress'
                        : item.kind === 'COMPANY_DEVELOPMENT_UPDATE'
                          ? 'Company Development Update'
                          : item.kind === 'PROMISE_EVENT'
                            ? 'Promise event'
                            : item.kind}
                    </p>
                    <p className="muted">
                      {item.date}
                      {item.datePrecision ? ` · ${item.datePrecision}` : ''}
                    </p>
                    <p>{item.summary}</p>
                  </li>
                ))}
              </ol>
            </section>
          ) : null}
          {detail.promiseRelationships && detail.promiseRelationships.length > 0 ? (
            <section>
              <h3>Promise relationships</h3>
              <ul className="history-list">
                {detail.promiseRelationships.map((relationship) => (
                  <li key={relationship.id}>
                    <p className="label-chip">
                      {relationship.direction} · {relationship.relationshipType} · {relationship.attribution} ·{' '}
                      {relationship.reviewStatus}
                    </p>
                    <p>
                      <Link to={`/promises/${relationship.otherPromiseId}`}>{relationship.otherPromiseId}</Link>
                    </p>
                    <p>{relationship.explanation}</p>
                  </li>
                ))}
              </ul>
            </section>
          ) : null}
          <section>
            <h3>History</h3>
            {((detail.events ?? []).length === 0 && (detail.observations ?? []).length === 0) ? (
              <p className="muted">No promise events or progress observations are recorded yet.</p>
            ) : null}
            <ol className="history-list">
              {(detail.events ?? []).map((event) => (
                <li key={event.id}>
                  <p className="label-chip">{event.eventType}</p>
                  <p className="muted">{event.occurredAt}</p>
                  {event.previousTerms ? <p>Previous terms: {event.previousTerms}</p> : null}
                  {event.newTerms ? <p>New terms: {event.newTerms}</p> : null}
                  {event.reason ? <p>{event.reason}</p> : null}
                  <SourceQuotes quotes={event.quotes} />
                </li>
              ))}
              {(detail.observations ?? []).map((observation) => (
                <li key={observation.id}>
                  <p className="label-chip">Progress observation</p>
                  <p className="muted">{observation.observedAt}</p>
                  <p>{observation.summary}</p>
                  {observation.progressPercent !== null ? (
                    <p className="muted">Observed progress {observation.progressPercent}%</p>
                  ) : null}
                  <SourceQuotes quotes={observation.quotes} />
                </li>
              ))}
            </ol>
          </section>
          <section>
            <h3>Quarterly promise assessment</h3>
            <p className="muted">Lifecycle, progress, and outcome are separate readings.</p>
            {(detail.assessments ?? []).length === 0 ? (
              <p className="muted">No quarterly promise assessment has been generated.</p>
            ) : (
              (detail.assessments ?? []).map((assessment) => (
                <article key={assessment.id} className="history-card">
                  <p className="label-chip">
                    AI-generated assessment · version {assessment.version}
                  </p>
                  <p className="muted">
                    {assessment.periodStart} to {assessment.periodEnd}
                    {assessment.generatedAt ? ` · generated ${assessment.generatedAt}` : ''}
                  </p>
                  {assessment.regenerationReason ? <p>{assessment.regenerationReason}</p> : null}
                  {assessment.supersededVersion != null ? (
                    <p className="muted">Supersedes version {assessment.supersededVersion}</p>
                  ) : null}
                  {assessment.insufficientEvidence ? (
                    <p className="label-chip label-chip-warn">Insufficient evidence</p>
                  ) : null}
                  <dl className="meta-grid">
                    <div>
                      <dt>Lifecycle</dt>
                      <dd>{assessment.lifecycleStatus}</dd>
                    </div>
                    <div>
                      <dt>Progress</dt>
                      <dd>{assessment.progress}</dd>
                    </div>
                    <div>
                      <dt>Outcome</dt>
                      <dd>{assessment.outcome}</dd>
                    </div>
                  </dl>
                  <p>{assessment.explanation}</p>
                  {assessment.interpretation ? (
                    <p>
                      <span className="label-chip">AI-inferred meaning</span> {assessment.interpretation}
                    </p>
                  ) : null}
                  {assessment.uncertainty ? <p className="muted">{assessment.uncertainty}</p> : null}
                  <SourceQuotes quotes={assessment.quotes} />
                  <OverridePanel targetType="PROMISE_ASSESSMENT" targetId={assessment.id} />
                  <FeedbackPanel entityType="PROMISE_ASSESSMENT" entityId={assessment.id} />
                </article>
              ))
            )}
          </section>
          <section>
            <h3>Verification evidence</h3>
            {detail.evidence.length === 0 ? (
              <p className="muted">
                No verification evidence has been recorded yet. That means the promise is still
                unassessed — not missed.
              </p>
            ) : (
              <ul className="evidence-list">
                {detail.evidence.map((item) => (
                  <li key={item.id}>
                    <p className="evidence-type">{item.sourceType.replace(/_/g, ' ')}</p>
                    <p>{item.text}</p>
                  </li>
                ))}
              </ul>
            )}
          </section>
          <FeedbackPanel entityType="PROMISE" entityId={detail.id} />
        </article>
      ) : null}
    </AppShell>
  )
}
