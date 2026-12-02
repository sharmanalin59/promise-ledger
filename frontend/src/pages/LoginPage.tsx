import { useState, type FormEvent } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'

export function LoginPage() {
  const { username, loading, login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [user, setUser] = useState('demo')
  const [password, setPassword] = useState('demo')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  if (!loading && username) {
    const redirect = (location.state as { from?: string } | null)?.from ?? '/companies'
    return <Navigate to={redirect} replace />
  }

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setSubmitting(true)
    setError(null)
    try {
      await login(user, password)
      navigate('/companies', { replace: true })
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Login failed.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <main className="login-shell">
      <section className="login-story">
        <p className="login-kicker">Promise Ledger</p>
        <h1>Track what management promises. Measure what gets delivered.</h1>
        <p className="lede">
          Follow management commentary across quarters. Track promises, progress, company developments
          and evidence-backed assessments.
        </p>
        <figure className="login-figure">
          <ResearchTimeline />
        </figure>
        <ul className="login-points">
          <li>
            <span>01</span>
            <p>Promise Progress and Promise Events, placed on the quarter they were reported.</p>
          </li>
          <li>
            <span>02</span>
            <p>Company Developments kept beside the statements that support them.</p>
          </li>
          <li>
            <span>03</span>
            <p>Evidence-linked assessments, with the source quote still attached.</p>
          </li>
          <li>
            <span>04</span>
            <p>Historical activity for every reconciliation run, without starting a new one.</p>
          </li>
        </ul>
      </section>
      <section className="login-panel">
        <p className="brand-mark">Promise Ledger</p>
        <h2>Sign in</h2>
        <p className="lede">The research workspace for the five covered companies.</p>
        <form onSubmit={onSubmit} className="login-form">
          <label>
            Username
            <input
              name="username"
              autoComplete="username"
              value={user}
              onChange={(e) => setUser(e.target.value)}
              required
            />
          </label>
          <label>
            Password
            <input
              name="password"
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
            />
          </label>
          {error ? (
            <p className="form-error" role="alert">
              {error}
            </p>
          ) : null}
          <button type="submit" disabled={submitting}>
            {submitting ? 'Signing in…' : 'Sign in'}
          </button>
        </form>
      </section>
    </main>
  )
}

function ResearchTimeline() {
  return (
    <svg viewBox="0 0 640 188" role="img" aria-label="Quarterly timeline of a commitment, later progress, and linked evidence">
      <rect x="0" y="0" width="640" height="188" rx="18" fill="#ffffff" />
      <rect x="1" y="1" width="638" height="186" rx="17" fill="none" stroke="#d5dde5" />
      <text x="28" y="32" fill="#115e59" fontSize="13" fontFamily="Manrope, sans-serif" fontWeight="700">
        FY2026
      </text>
      <text x="548" y="32" fill="#3b4a5a" fontSize="12" fontFamily="Manrope, sans-serif">
        Delivered
      </text>
      <line x1="48" y1="86" x2="592" y2="86" stroke="#d5dde5" strokeWidth="2" />
      <polyline points="88,86 216,62 360,70 504,50" fill="none" stroke="#0f766e" strokeWidth="2.5" />
      <Quarter x={88} label="Q1" note="Commitment" cy={86} />
      <Quarter x={216} label="Q2" note="Progress" cy={62} />
      <Quarter x={360} label="Q3" note="Evidence" cy={70} />
      <Quarter x={504} label="Q4" note="Event" cy={50} />
      <rect x="28" y="132" width="584" height="36" rx="10" fill="#f3f6f8" stroke="#d5dde5" />
      <text x="44" y="155" fill="#12202e" fontSize="12" fontFamily="Manrope, sans-serif" fontWeight="700">
        Source quote
      </text>
      <text x="132" y="155" fill="#3b4a5a" fontSize="12" fontFamily="Manrope, sans-serif">
        Kept with the Q3 assessment
      </text>
    </svg>
  )
}

function Quarter({ x, label, note, cy }: { x: number; label: string; note: string; cy: number }) {
  return (
    <g>
      <circle cx={x} cy={cy} r="7" fill="#ffffff" stroke="#0f766e" strokeWidth="2.5" />
      <text x={x} y="104" textAnchor="middle" fill="#12202e" fontSize="13" fontFamily="Manrope, sans-serif" fontWeight="700">
        {label}
      </text>
      <text x={x} y="120" textAnchor="middle" fill="#3b4a5a" fontSize="11" fontFamily="Manrope, sans-serif">
        {note}
      </text>
    </g>
  )
}
