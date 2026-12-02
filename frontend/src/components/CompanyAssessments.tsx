import { useEffect, useState } from 'react'
import { apiGet } from '../api/client'
import type { CompanyAssessmentItem } from '../api/types'
import { FeedbackPanel } from './FeedbackPanel'
import { OverridePanel } from './OverridePanel'
import { StatePanel } from './StatePanel'

export function CompanyAssessments({ companyId }: { companyId: string }) {
  const [items, setItems] = useState<CompanyAssessmentItem[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    setItems(null)
    setError(null)
    apiGet<CompanyAssessmentItem[]>(`/api/companies/${companyId}/assessments`)
      .then((data) => {
        if (!cancelled) {
          setItems(data)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : 'Could not load the quarterly assessment.')
        }
      })
    return () => {
      cancelled = true
    }
  }, [companyId])

  return (
    <section id="assessment" className="ledger-section" aria-label="Quarterly company assessment">
      <h2>Quarterly company assessment</h2>
      {error ? <StatePanel title="Could not load the quarterly assessment" message={error} /> : null}
      {!error && items === null ? (
        <StatePanel title="Loading" message="Loading the quarterly company assessment…" />
      ) : null}
      {!error && items && items.length === 0 ? (
        <StatePanel
          title="No quarterly assessment"
          message="No quarterly company assessment has been generated. Half-year, nine-month, and annual views are not part of this screen."
        />
      ) : null}
      {!error && items
        ? items.map((assessment) => (
            <article key={assessment.id} className="history-card">
              <p className="label-chip">AI-generated assessment · version {assessment.version}</p>
              <p className="muted">
                {assessment.periodStart} to {assessment.periodEnd}
                {assessment.generatedAt ? ` · generated ${assessment.generatedAt}` : ''}
              </p>
              {assessment.regenerationReason ? <p>{assessment.regenerationReason}</p> : null}
              {assessment.supersededVersion != null ? (
                <p className="muted">Supersedes version {assessment.supersededVersion}</p>
              ) : null}
              {assessment.inputs && assessment.inputs.length > 0 ? (
                <p className="muted">
                  Recorded inputs: {assessment.inputs.map((input) => input.inputType).join(', ')}
                </p>
              ) : null}
              {assessment.insufficientEvidence ? (
                <p className="label-chip label-chip-warn">Insufficient evidence</p>
              ) : null}
              <p>{assessment.summary}</p>
              {assessment.businessDirection ? (
                <p>
                  <span className="muted">Business direction · </span>
                  {assessment.businessDirection}
                </p>
              ) : null}
              {assessment.keyChanges ? (
                <p>
                  <span className="muted">Key changes · </span>
                  {assessment.keyChanges}
                </p>
              ) : null}
              {assessment.inferredMeaning ? (
                <p>
                  <span className="label-chip">AI-inferred meaning</span> {assessment.inferredMeaning}
                </p>
              ) : null}
              {assessment.risks ? <p>Risks: {assessment.risks}</p> : null}
              {assessment.opportunities ? <p>Opportunities: {assessment.opportunities}</p> : null}
              <OverridePanel targetType="COMPANY_ASSESSMENT" targetId={assessment.id} />
              <FeedbackPanel entityType="COMPANY_ASSESSMENT" entityId={assessment.id} />
            </article>
          ))
        : null}
    </section>
  )
}
