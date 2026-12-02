import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { ApiRequestError, apiGet, apiUpload } from '../api/client'
import type { Company, CompanyLedger, StoredTranscript } from '../api/types'
import { AppShell } from '../components/AppShell'
import { StatePanel } from '../components/StatePanel'

export function UploadTranscriptPage() {
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const presetCompanyId = params.get('companyId')
  const [companies, setCompanies] = useState<Company[] | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [companyQuery, setCompanyQuery] = useState('')
  const [ticker, setTicker] = useState('')
  const [fiscalYear, setFiscalYear] = useState('2026')
  const [fiscalQuarter, setFiscalQuarter] = useState('1')
  const [file, setFile] = useState<File | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [existing, setExisting] = useState<{ companyId: string; transcriptId?: string; message: string } | null>(null)

  useEffect(() => {
    let cancelled = false
    apiGet<Company[]>('/api/companies')
      .then((data) => {
        if (!cancelled) {
          setCompanies(data)
          const preset = data.find((company) => company.id === presetCompanyId)
          setTicker(preset?.ticker ?? data[0]?.ticker ?? '')
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setLoadError(err instanceof Error ? err.message : 'Could not load companies.')
        }
      })
    return () => {
      cancelled = true
    }
  }, [presetCompanyId])

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    if (!file) {
      setError('Choose a PDF file.')
      return
    }
    setSubmitting(true)
    setError(null)
    setExisting(null)
    const body = new FormData()
    body.set('companyTicker', ticker)
    body.set('fiscalYear', fiscalYear)
    body.set('fiscalQuarter', fiscalQuarter)
    body.set('file', file)
    try {
      const saved = await apiUpload<StoredTranscript>('/api/transcripts/pdf', body)
      const company = companies?.find((item) => item.ticker === saved.companyTicker)
      navigate(company ? `/companies/${company.id}` : '/companies', { replace: true })
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Upload failed.'
      if (err instanceof ApiRequestError && err.status === 409) {
        const company = companies?.find((item) => item.ticker === ticker)
        let transcriptId: string | undefined
        if (company) {
          try {
            const ledger = await apiGet<CompanyLedger>(`/api/companies/${company.id}`)
            transcriptId = ledger.quarters.find(
              (quarter) => quarter.fiscalYear === Number(fiscalYear) && quarter.fiscalQuarter === Number(fiscalQuarter),
            )?.transcriptId
          } catch {
            transcriptId = undefined
          }
        }
        setExisting({
          companyId: company?.id ?? '',
          transcriptId,
          message: `${message} The stored transcript was not replaced, and extraction was not started again.`,
        })
      } else {
        setError(message)
      }
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <AppShell
      title="Upload transcript"
      companyId={presetCompanyId ?? undefined}
      crumbs={[{ label: 'Upload transcript' }]}
    >
      <p className="crumb">
        <Link to="/companies">Companies</Link>
      </p>
      <p className="lede">
        Upload an earnings-call PDF for one company and fiscal quarter. The text is stored for later
        promise extraction.
      </p>
      {loadError ? <StatePanel title="Could not load companies" message={loadError} /> : null}
      {!loadError && companies === null ? (
        <StatePanel title="Loading" message="Loading companies…" />
      ) : null}
      {!loadError && companies ? (
        <form onSubmit={onSubmit} className="login-form upload-form">
          <label>
            Find company
            <input
              aria-label="Find company"
              value={companyQuery}
              onChange={(event) => setCompanyQuery(event.target.value)}
              placeholder="Name or ticker"
            />
          </label>
          <label>
            Company
            <select value={ticker} onChange={(event) => setTicker(event.target.value)} required>
              {companies
                .filter((company) =>
                  `${company.name} ${company.ticker}`.toLowerCase().includes(companyQuery.trim().toLowerCase()),
                )
                .map((company) => (
                <option key={company.id} value={company.ticker}>
                  {company.name} ({company.ticker})
                </option>
              ))}
            </select>
          </label>
          <label>
            Fiscal year
            <input
              name="fiscalYear"
              inputMode="numeric"
              value={fiscalYear}
              onChange={(event) => setFiscalYear(event.target.value)}
              required
            />
          </label>
          <label>
            Fiscal quarter
            <select
              value={fiscalQuarter}
              onChange={(event) => setFiscalQuarter(event.target.value)}
              required
            >
              <option value="1">Q1</option>
              <option value="2">Q2</option>
              <option value="3">Q3</option>
              <option value="4">Q4</option>
            </select>
          </label>
          <label>
            PDF
            <input
              name="file"
              type="file"
              accept="application/pdf,.pdf"
              onChange={(event) => setFile(event.target.files?.[0] ?? null)}
              required
            />
          </label>
          {existing ? (
            <div role="alert">
              <p className="form-error">{existing.message}</p>
              {existing.transcriptId ? (
                <p>
                  <Link to={`/transcripts/${existing.transcriptId}`}>Open the existing transcript</Link>
                </p>
              ) : null}
              {existing.companyId ? (
                <p>
                  <Link to={`/companies/${existing.companyId}`}>Back to the company</Link>
                </p>
              ) : null}
            </div>
          ) : null}
          {error ? (
            <p className="form-error" role="alert">
              {error}
            </p>
          ) : null}
          <button type="submit" disabled={submitting || companies.length === 0}>
            {submitting ? 'Uploading…' : 'Upload PDF'}
          </button>
        </form>
      ) : null}
    </AppShell>
  )
}
