import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { apiGet } from '../api/client'
import type { CompanyLedger } from '../api/types'
import { ActivityBoard } from '../components/ActivityBoard'
import { AppShell } from '../components/AppShell'

export function ActivityPage() {
  return (
    <AppShell title="Activity" context="All companies" crumbs={[{ label: 'Activity' }]}>
      <ActivityBoard />
    </AppShell>
  )
}

export function CompanyActivityPage() {
  const { companyId } = useParams()
  const [ticker, setTicker] = useState<string | null>(null)

  useEffect(() => {
    if (!companyId) {
      return
    }
    let cancelled = false
    apiGet<CompanyLedger>(`/api/companies/${companyId}`)
      .then((ledger) => {
        if (!cancelled) {
          setTicker(ledger.ticker)
        }
      })
      .catch(() => {
        if (!cancelled) {
          setTicker(null)
        }
      })
    return () => {
      cancelled = true
    }
  }, [companyId])

  return (
    <AppShell
      title="Activity"
      context="This company"
      companyId={companyId}
      companyTicker={ticker ?? undefined}
      crumbs={[
        { label: 'Companies', to: '/companies' },
        { label: ticker ?? 'Company', to: companyId ? `/companies/${companyId}` : undefined },
        { label: 'Activity' },
      ]}
    >
      {companyId ? <ActivityBoard companyId={companyId} /> : null}
    </AppShell>
  )
}
