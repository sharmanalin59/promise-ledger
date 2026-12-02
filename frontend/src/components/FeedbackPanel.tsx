import { useEffect, useState } from 'react'
import { apiGet, apiMutate } from '../api/client'
import type { AnalystFeedbackItem } from '../api/types'

const FEEDBACK_TYPES = ['DISAGREEMENT', 'CORRECTION', 'ADDITIONAL_CONTEXT', 'APPROVAL'] as const

type Props = {
  entityType: string
  entityId: string
}

export function FeedbackPanel({ entityType, entityId }: Props) {
  const [items, setItems] = useState<AnalystFeedbackItem[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [feedbackType, setFeedbackType] = useState<(typeof FEEDBACK_TYPES)[number]>('ADDITIONAL_CONTEXT')
  const [body, setBody] = useState('')
  const [saving, setSaving] = useState(false)
  const [editingId, setEditingId] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    setItems(null)
    setError(null)
    apiGet<AnalystFeedbackItem[]>(
      `/api/feedback?entityType=${entityType}&entityId=${entityId}`,
    )
      .then((data) => {
        if (!cancelled) {
          setItems(data)
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : 'Could not load analyst feedback.')
        }
      })
    return () => {
      cancelled = true
    }
  }, [entityType, entityId])

  async function save() {
    setSaving(true)
    setError(null)
    try {
      if (editingId) {
        const updated = await apiMutate<AnalystFeedbackItem>(`/api/feedback/${editingId}`, 'PUT', {
          feedbackType,
          body,
        })
        setItems((current) => current?.map((item) => (item.id === editingId && updated ? updated : item)) ?? [])
        setEditingId(null)
      } else {
        const created = await apiMutate<AnalystFeedbackItem>('/api/feedback', 'POST', {
          entityType,
          entityId,
          feedbackType,
          body,
        })
        if (created) {
          setItems((current) => [...(current ?? []), created])
        }
      }
      setBody('')
      setFeedbackType('ADDITIONAL_CONTEXT')
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save analyst feedback.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <section className="analyst-panel" aria-label="Analyst feedback">
      <h3>Analyst feedback</h3>
      <p className="label-note">Analyst-provided context. This is not a verified company fact.</p>
      {error ? <p className="form-error">{error}</p> : null}
      {items === null && !error ? <p className="muted">Loading your feedback…</p> : null}
      {items && items.length === 0 ? <p className="muted">You have not recorded feedback on this record.</p> : null}
      {items && items.length > 0 ? (
        <ul className="history-list">
          {items.map((item) => (
            <li key={item.id}>
              <p className="label-chip">Analyst feedback · {item.feedbackType.split('_').join(' ')}</p>
              <p>{item.body}</p>
              <button
                type="button"
                className="ghost"
                onClick={() => {
                  setEditingId(item.id)
                  setFeedbackType(item.feedbackType as (typeof FEEDBACK_TYPES)[number])
                  setBody(item.body)
                }}
              >
                Edit
              </button>
            </li>
          ))}
        </ul>
      ) : null}
      <form
        className="analyst-form"
        onSubmit={(event) => {
          event.preventDefault()
          void save()
        }}
      >
        <label>
          Feedback type
          <select value={feedbackType} onChange={(event) => setFeedbackType(event.target.value as (typeof FEEDBACK_TYPES)[number])}>
            {FEEDBACK_TYPES.map((type) => (
              <option key={type} value={type}>
                {type.split('_').join(' ')}
              </option>
            ))}
          </select>
        </label>
        <label>
          Your note
          <textarea value={body} onChange={(event) => setBody(event.target.value)} required rows={3} />
        </label>
        <button type="submit" className="text-button" disabled={saving || body.trim() === ''}>
          {saving ? 'Saving…' : editingId ? 'Save edit' : 'Add feedback'}
        </button>
      </form>
    </section>
  )
}
