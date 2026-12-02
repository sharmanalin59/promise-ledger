import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiGet, apiMutate } from '../api/client'
import type { ExtractionStatus, ReconciliationRun } from '../api/types'

type ListedPromise = {
  id: string
  statement: string
  category: string | null
  timeframe: string | null
  assessment: string
}
import { StatusBadge } from './StatusBadge'

type Props = {
  companyId?: string
  transcriptId: string
  fiscalYear: number
  fiscalQuarter: number
  extractionStatus: ExtractionStatus
  extractionError: string | null
  promises: ListedPromise[]
  transcriptText?: string
  refreshToken: number
}

const STATUS_LABEL: Record<ExtractionStatus, string> = {
  NOT_EXTRACTED: 'Not extracted',
  PENDING: 'Pending',
  EXTRACTED: 'Extracted',
  FAILED: 'Failed',
}

export function TranscriptQuarter({
  companyId,
  transcriptId,
  fiscalYear,
  fiscalQuarter,
  extractionStatus,
  extractionError,
  promises,
  transcriptText,
  refreshToken,
}: Props) {
  const [textOpen, setTextOpen] = useState(false)
  const [promisesOpen, setPromisesOpen] = useState(false)
  const [text, setText] = useState<string | null>(transcriptText ?? null)
  const [textLoading, setTextLoading] = useState(false)
  const [textError, setTextError] = useState<string | null>(null)
  const [heldPending, setHeldPending] = useState(false)
  const [requestError, setRequestError] = useState<string | null>(null)
  const [extracting, setExtracting] = useState(false)
  const [reconciling, setReconciling] = useState(false)
  const [reconcileRun, setReconcileRun] = useState<ReconciliationRun | null>(null)

  useEffect(() => {
    setHeldPending(false)
    setRequestError(null)
    setReconcileRun(null)
  }, [refreshToken])

  useEffect(() => {
    if (transcriptText !== undefined) {
      setText(transcriptText)
      setTextError(null)
      setTextLoading(false)
    }
  }, [transcriptText])

  const displayed: ExtractionStatus = heldPending
    ? 'PENDING'
    : requestError
      ? 'FAILED'
      : extractionStatus

  async function toggleText() {
    const next = !textOpen
    setTextOpen(next)
    if (!next || text !== null || transcriptText !== undefined) {
      return
    }
    setTextLoading(true)
    setTextError(null)
    try {
      const detail = await apiGet<{ text: string }>(`/api/transcripts/${transcriptId}`)
      setText(detail.text)
    } catch (err) {
      setTextError(err instanceof Error ? err.message : 'Could not load the transcript.')
    } finally {
      setTextLoading(false)
    }
  }

  async function reconcile() {
    setReconciling(true)
    setRequestError(null)
    try {
      const run = await apiMutate<ReconciliationRun>(`/api/transcripts/${transcriptId}/reconcile`, 'POST')
      setReconcileRun(run)
    } catch (err) {
      setRequestError(err instanceof Error ? err.message : 'Reconciliation request failed.')
    } finally {
      setReconciling(false)
    }
  }

  async function extract() {
    setExtracting(true)
    setRequestError(null)
    try {
      await apiMutate(`/api/transcripts/${transcriptId}/extract`, 'POST')
      setHeldPending(true)
    } catch (err) {
      setRequestError(err instanceof Error ? err.message : 'Extraction request failed.')
    } finally {
      setExtracting(false)
    }
  }

  const heading = `FY${fiscalYear} Q${fiscalQuarter}`
  const failureMessage = requestError ?? extractionError

  return (
    <section className="quarter-block" aria-label={heading}>
      <h2 className="quarter-title">{heading}</h2>
      <div className="quarter-sections">
        <div className="disclosure">
          <div className="disclosure-bar">
            <button
              type="button"
              className="disclosure-toggle"
              aria-expanded={textOpen}
              onClick={toggleText}
            >
              View Transcript
            </button>
          </div>
          {textOpen ? (
            <div className="disclosure-body">
              {textLoading ? <p className="muted">Loading transcript…</p> : null}
              {textError ? <p className="form-error">{textError}</p> : null}
              {text !== null ? <pre className="transcript-text">{text}</pre> : null}
            </div>
          ) : null}
        </div>
        <div className="disclosure">
          <div className="disclosure-bar">
            <button
              type="button"
              className="disclosure-toggle"
              aria-expanded={promisesOpen}
              onClick={() => setPromisesOpen((open) => !open)}
            >
              Promises
            </button>
            <span className={`status-chip status-${displayed.toLowerCase()}`}>{STATUS_LABEL[displayed]}</span>
            {displayed === 'NOT_EXTRACTED' ? (
              <button type="button" className="extract-button" onClick={extract} disabled={extracting}>
                {extracting ? 'Extracting…' : 'Extract'}
              </button>
            ) : null}
            {displayed === 'EXTRACTED' ? (
              <button type="button" className="extract-button" onClick={() => void reconcile()} disabled={reconciling}>
                {reconciling ? 'Reconciling…' : 'Retry reconciliation'}
              </button>
            ) : null}
          </div>
          {reconcileRun ? (
            <p>
              Retry accepted. Run {reconcileRun.id} is {reconcileRun.status}.
              {reconcileRun.searchSummary ? ` ${reconcileRun.searchSummary}` : ''}{' '}
              {companyId ? (
                <Link to={`/companies/${companyId}/activity?run=${reconcileRun.id}`}>Open activity</Link>
              ) : (
                <Link to={`/activity?run=${reconcileRun.id}`}>Open activity</Link>
              )}
            </p>
          ) : null}
          {promisesOpen ? (
            <div className="disclosure-body">
              {displayed === 'PENDING' ? (
                <p className="muted">Extraction is in progress. Refresh the page to load the result.</p>
              ) : null}
              {displayed === 'NOT_EXTRACTED' ? (
                <p className="muted">Extraction has not been requested for this transcript.</p>
              ) : null}
              {displayed === 'FAILED' ? (
                <p className="form-error">{failureMessage || 'Extraction failed.'}</p>
              ) : null}
              {displayed === 'EXTRACTED' && promises.length === 0 ? (
                <p className="muted">Extraction finished and found no promises.</p>
              ) : null}
              {displayed === 'EXTRACTED' && promises.length > 0 ? (
                <ul className="promise-list">
                  {promises.map((promise) => (
                    <li key={promise.id}>
                      <Link to={`/promises/${promise.id}`} className="promise-row">
                        <div>
                          <p className="promise-statement">{promise.statement}</p>
                          <p className="muted">
                            {[promise.category, promise.timeframe].filter(Boolean).join(' · ') ||
                              'No timeframe recorded'}
                          </p>
                        </div>
                        <StatusBadge assessment={promise.assessment} />
                      </Link>
                    </li>
                  ))}
                </ul>
              ) : null}
            </div>
          ) : null}
        </div>
      </div>
    </section>
  )
}
