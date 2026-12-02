import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiGet } from '../api/client'
import type { CompanyDevelopmentItem } from '../api/types'
import { FeedbackPanel } from './FeedbackPanel'
import { SourceQuotes } from './SourceQuotes'
import { StatePanel } from './StatePanel'

export function CompanyDevelopments({ companyId }: { companyId: string }) {
  const [items, setItems] = useState<CompanyDevelopmentItem[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    setItems(null)
    setError(null)
    apiGet<CompanyDevelopmentItem[]>(`/api/companies/${companyId}/developments`)
      .then((data) => {
        if (!cancelled) {
          setItems(data)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : 'Could not load company developments.')
        }
      })
    return () => {
      cancelled = true
    }
  }, [companyId])

  return (
    <section id="developments" className="ledger-section" aria-label="Company developments">
      <h2>Company developments</h2>
      <p className="muted">Developments are tracked separately from promises. A development can stand on its own.</p>
      {error ? <StatePanel title="Could not load company developments" message={error} /> : null}
      {!error && items === null ? (
        <StatePanel title="Loading" message="Loading company developments…" />
      ) : null}
      {!error && items && items.length === 0 ? (
        <StatePanel
          title="No company developments"
          message="No company developments are recorded. That is an empty history, not a missed promise."
        />
      ) : null}
      {!error && items
        ? items.map((development) => (
            <article key={development.id} className="history-card">
              <p className="label-chip">
                {development.developmentType} · {development.status}
                {development.attribution ? ` · ${development.attribution}` : ''}
              </p>
              <h3>
                <Link to={`/companies/${companyId}/developments/${development.id}`}>{development.description}</Link>
              </h3>
              {development.firstReportedDate ? (
                <p className="muted">First reported {development.firstReportedDate}</p>
              ) : null}
              {development.promises.length === 0 ? (
                <p className="muted">No related promise.</p>
              ) : (
                <ul>
                  {development.promises.map((promise) => (
                    <li key={promise.id}>
                      <Link to={`/promises/${promise.id}`}>{promise.statement}</Link>
                      <span className="muted"> · {promise.relationshipType}</span>
                    </li>
                  ))}
                </ul>
              )}
              <h4>Company Development Updates</h4>
              {development.updates.length === 0 ? <p className="muted">No updates are recorded.</p> : null}
              <ol className="history-list">
                {development.updates.map((update) => (
                  <li key={update.id}>
                    <p>{update.summary}</p>
                    {update.attribution ? <p className="muted">Attribution {update.attribution}</p> : null}
                    <SourceQuotes quotes={update.quotes} />
                  </li>
                ))}
              </ol>
              <FeedbackPanel entityType="COMPANY_DEVELOPMENT" entityId={development.id} />
            </article>
          ))
        : null}
    </section>
  )
}
