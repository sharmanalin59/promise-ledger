import { useEffect, useState } from 'react'
import { apiGet, apiMutate } from '../api/client'
import type { AssessmentOverrideItem } from '../api/types'

type Props = {
  targetType: 'PROMISE_ASSESSMENT' | 'COMPANY_ASSESSMENT'
  targetId: string
}

export function OverridePanel({ targetType, targetId }: Props) {
  const [items, setItems] = useState<AssessmentOverrideItem[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [note, setNote] = useState('')
  const [progress, setProgress] = useState('')
  const [summary, setSummary] = useState('')
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    let cancelled = false
    setItems(null)
    setError(null)
    apiGet<AssessmentOverrideItem[]>(
      `/api/assessment-overrides?targetType=${targetType}&targetId=${targetId}`,
    )
      .then((data) => {
        if (!cancelled) {
          setItems(data)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : 'Could not load assessment overrides.')
        }
      })
    return () => {
      cancelled = true
    }
  }, [targetType, targetId])

  async function save() {
    setSaving(true)
    setError(null)
    try {
      const created = await apiMutate<AssessmentOverrideItem>('/api/assessment-overrides', 'POST', {
        targetType,
        targetId,
        note: note.trim() === '' ? null : note,
        progress: targetType === 'PROMISE_ASSESSMENT' && progress !== '' ? progress : null,
        summary: targetType === 'COMPANY_ASSESSMENT' && summary.trim() !== '' ? summary : null,
      })
      if (created) {
        setItems((current) => [...(current ?? []), created])
      }
      setNote('')
      setProgress('')
      setSummary('')
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save the override.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <section className="analyst-panel" aria-label="Assessment overrides">
      <h4>Analyst overrides</h4>
      <p className="label-note">
        An override is analyst-provided context. It does not replace the AI-generated assessment.
      </p>
      {error ? <p className="form-error">{error}</p> : null}
      {items === null && !error ? <p className="muted">Loading overrides…</p> : null}
      {items && items.length === 0 ? <p className="muted">No analyst override is recorded for this version.</p> : null}
      {items && items.length > 0 ? (
        <ol className="history-list">
          {items.map((item) => (
            <li key={item.id}>
              <p className="label-chip">Analyst override · {item.author}</p>
              {item.note ? <p>{item.note}</p> : null}
              {item.progress ? <p className="muted">Progress override: {item.progress}</p> : null}
              {item.outcome ? <p className="muted">Outcome override: {item.outcome}</p> : null}
              {item.summary ? <p>{item.summary}</p> : null}
            </li>
          ))}
        </ol>
      ) : null}
      <form
        className="analyst-form"
        onSubmit={(event) => {
          event.preventDefault()
          void save()
        }}
      >
        {targetType === 'PROMISE_ASSESSMENT' ? (
          <label>
            Progress override
            <select value={progress} onChange={(event) => setProgress(event.target.value)}>
              <option value="">Leave unchanged</option>
              <option value="ON_TRACK">ON TRACK</option>
              <option value="AT_RISK">AT RISK</option>
              <option value="BEHIND">BEHIND</option>
              <option value="INSUFFICIENT_EVIDENCE">INSUFFICIENT EVIDENCE</option>
            </select>
          </label>
        ) : (
          <label>
            Summary override
            <textarea value={summary} onChange={(event) => setSummary(event.target.value)} rows={3} />
          </label>
        )}
        <label>
          Note
          <textarea value={note} onChange={(event) => setNote(event.target.value)} rows={2} />
        </label>
        <button
          type="submit"
          className="text-button"
          disabled={saving || (note.trim() === '' && progress === '' && summary.trim() === '')}
        >
          {saving ? 'Saving…' : 'Add override'}
        </button>
      </form>
    </section>
  )
}
