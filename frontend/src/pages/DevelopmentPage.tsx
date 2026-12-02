import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { apiGet } from '../api/client'
import type { CompanyDevelopmentItem } from '../api/types'
import { AppShell } from '../components/AppShell'
import { FeedbackPanel } from '../components/FeedbackPanel'
import { SourceQuotes } from '../components/SourceQuotes'
import { StatePanel } from '../components/StatePanel'

export function DevelopmentPage() {
  const { companyId, developmentId } = useParams()
  const [item, setItem] = useState<CompanyDevelopmentItem | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!companyId || !developmentId) {
      return
    }
    let cancelled = false
    setItem(null)
    setError(null)
    apiGet<CompanyDevelopmentItem>(`/api/companies/${companyId}/developments/${developmentId}`)
      .then((data) => {
        if (!cancelled) {
          setItem(data)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : 'Could not load this development.')
        }
      })
    return () => {
      cancelled = true
    }
  }, [companyId, developmentId])

  return (
    <AppShell
      title="Development"
      companyId={companyId}
      crumbs={[
        { label: 'Companies', to: '/companies' },
        { label: 'Company', to: companyId ? `/companies/${companyId}` : undefined },
        { label: 'Development' },
      ]}
    >
      {error ? <StatePanel title="Could not load this development" message={error} /> : null}
      {!error && item === null ? <StatePanel title="Loading" message="Loading the development timeline…" /> : null}
      {item ? (
        <article className="history-card">
          <p className="label-chip">
            {item.developmentType} · {item.status}
          </p>
          <h2>{item.description}</h2>
          {item.firstReportedDate ? <p className="muted">First reported {item.firstReportedDate}</p> : null}
          <h3>Related promises</h3>
          {item.promises.length === 0 ? <p className="muted">No related promise.</p> : null}
          <ul>
            {item.promises.map((promise) => (
              <li key={promise.id}>
                <Link to={`/promises/${promise.id}`}>{promise.statement}</Link>
                <span className="muted"> · {promise.relationshipType}</span>
              </li>
            ))}
          </ul>
          <h3>Company Development Updates</h3>
          {item.updates.length === 0 ? <p className="muted">No updates are recorded.</p> : null}
          <ol className="history-list">
            {item.updates.map((update) => (
              <li key={update.id}>
                <p>{update.summary}</p>
                <SourceQuotes quotes={update.quotes} />
              </li>
            ))}
          </ol>
          <FeedbackPanel entityType="COMPANY_DEVELOPMENT" entityId={item.id} />
        </article>
      ) : null}
    </AppShell>
  )
}
