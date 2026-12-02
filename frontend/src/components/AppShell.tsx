import type { ReactNode } from 'react'
import { Link, NavLink, useLocation } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'

type Crumb = {
  label: string
  to?: string
}

type Props = {
  title: string
  crumbs?: Crumb[]
  context?: string
  companyId?: string
  companyTicker?: string
  children: ReactNode
}

export function AppShell({ title, crumbs, context, companyId, companyTicker, children }: Props) {
  const { username, logout } = useAuth()
  const location = useLocation()
  const researchActive = companyId
    ? location.pathname.includes(`/companies/${companyId}/quarters/`) ||
      location.pathname.endsWith(`/companies/${companyId}/research`)
    : false

  return (
    <div className="app-shell">
      <header className="topbar">
        <Link to="/companies" className="brand-link">
          PromiseLedger
        </Link>
        <div className="topbar-meta">
          <span>{username}</span>
          <button type="button" className="ghost" onClick={() => void logout()}>
            Sign out
          </button>
        </div>
      </header>
      <div className="workspace">
        <nav className="sidebar" aria-label="Primary">
          <p className="nav-label">Workspace</p>
          <NavLink to="/companies" end={false} className={({ isActive }) => (isActive ? 'active' : undefined)}>
            Companies
          </NavLink>
          <NavLink to="/activity">Activity</NavLink>
          <NavLink to="/transcripts/upload">Upload transcript</NavLink>
          {companyId ? (
            <>
              <p className="nav-label">
                {companyTicker ?? 'Company'}
              </p>
              <NavLink to={`/companies/${companyId}`} end>
                Overview
              </NavLink>
              <NavLink
                to={`/companies/${companyId}/research`}
                className={researchActive ? 'active' : undefined}
              >
                Quarterly Research
              </NavLink>
              <NavLink to={`/companies/${companyId}/promises`}>Promises</NavLink>
              <NavLink to={`/companies/${companyId}/developments`}>Developments</NavLink>
              <NavLink to={`/companies/${companyId}/activity`}>Activity</NavLink>
              <NavLink to={`/companies/${companyId}/transcripts`}>Transcripts</NavLink>
            </>
          ) : null}
        </nav>
        <main className="page">
          {crumbs && crumbs.length > 0 ? (
            <p className="crumb">
              {crumbs.map((crumb, index) => (
                <span key={`${crumb.label}-${index}`}>
                  {index > 0 ? ' / ' : null}
                  {crumb.to ? <Link to={crumb.to}>{crumb.label}</Link> : crumb.label}
                </span>
              ))}
            </p>
          ) : null}
          <div className="context-bar">
            <h1>{title}</h1>
            {context ? <p className="muted">{context}</p> : null}
          </div>
          {children}
        </main>
      </div>
    </div>
  )
}
