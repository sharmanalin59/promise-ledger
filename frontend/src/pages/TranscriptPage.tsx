import { useCallback, useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { apiGet } from '../api/client'
import type { TranscriptDetail } from '../api/types'
import { AppShell } from '../components/AppShell'
import { StatePanel } from '../components/StatePanel'
import { TranscriptQuarter } from '../components/TranscriptQuarter'

export function TranscriptPage() {
  const { transcriptId } = useParams()
  const [transcript, setTranscript] = useState<TranscriptDetail | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [refreshError, setRefreshError] = useState<string | null>(null)
  const [refreshing, setRefreshing] = useState(false)
  const [refreshToken, setRefreshToken] = useState(0)

  const load = useCallback(
    async (kind: 'initial' | 'refresh') => {
      if (!transcriptId) {
        return
      }
      if (kind === 'initial') {
        setTranscript(null)
        setError(null)
      } else {
        setRefreshing(true)
      }
      setRefreshError(null)
      try {
        const data = await apiGet<TranscriptDetail>(`/api/transcripts/${transcriptId}`)
        setTranscript(data)
        if (kind === 'refresh') {
          setRefreshToken((token) => token + 1)
        }
      } catch (err) {
        const message = err instanceof Error ? err.message : 'Could not load transcript.'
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
    [transcriptId],
  )

  useEffect(() => {
    void load('initial')
  }, [load])

  const title = transcript
    ? `${transcript.companyTicker} FY${transcript.fiscalYear} Q${transcript.fiscalQuarter}`
    : 'Transcript'

  return (
    <AppShell
      title={title}
      companyId={transcript?.companyId}
      companyTicker={transcript?.companyTicker}
      crumbs={
        transcript
          ? [
              { label: 'Companies', to: '/companies' },
              { label: transcript.companyTicker, to: `/companies/${transcript.companyId}` },
              { label: 'Transcript' },
            ]
          : undefined
      }
    >
      {transcript ? (
        <p className="page-actions">
          <button type="button" className="text-button" onClick={() => void load('refresh')} disabled={refreshing}>
            {refreshing ? 'Refreshing…' : 'Refresh'}
          </button>
        </p>
      ) : null}
      {refreshError ? <p className="form-error">{refreshError}</p> : null}
      {error ? <StatePanel title="Could not load transcript" message={error} /> : null}
      {!error && transcript === null ? (
        <StatePanel title="Loading" message="Loading the transcript and its promises…" />
      ) : null}
      {transcript ? (
        <TranscriptQuarter
          companyId={transcript.companyId}
          transcriptId={transcript.id}
          fiscalYear={transcript.fiscalYear}
          fiscalQuarter={transcript.fiscalQuarter}
          extractionStatus={transcript.extractionStatus}
          extractionError={transcript.extractionError}
          promises={transcript.promises}
          transcriptText={transcript.text}
          refreshToken={refreshToken}
        />
      ) : null}
    </AppShell>
  )
}
