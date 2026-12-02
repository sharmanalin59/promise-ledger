import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AuthProvider } from '../auth/AuthContext'
import { LoginPage } from './LoginPage'

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('LoginPage', () => {
  beforeEach(() => {
    vi.unstubAllGlobals()
  })

  it('introduces the research product and keeps the sign-in form prominent', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo) => {
        if (String(input).includes('/api/auth/me')) {
          return new Response('no session', { status: 401 })
        }
        return new Response('not found', { status: 404 })
      }),
    )

    render(
      <MemoryRouter initialEntries={['/login']}>
        <AuthProvider>
          <LoginPage />
        </AuthProvider>
      </MemoryRouter>,
    )

    expect(
      await screen.findByRole('heading', {
        name: 'Track what management promises. Measure what gets delivered.',
      }),
    ).toBeInTheDocument()
    expect(
      screen.getByText(
        'Follow management commentary across quarters. Track promises, progress, company developments and evidence-backed assessments.',
      ),
    ).toBeInTheDocument()
    expect(screen.getByText(/Promise Progress and Promise Events/)).toBeInTheDocument()
    expect(screen.getByText(/Company Developments/)).toBeInTheDocument()
    expect(screen.getByText(/Evidence-linked assessments/)).toBeInTheDocument()
    expect(screen.getByText(/Historical activity/)).toBeInTheDocument()
    expect(
      screen.getByRole('img', { name: /Quarterly timeline of a commitment/ }),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
    expect(screen.getByLabelText('Username')).toBeRequired()
    expect(screen.getByLabelText('Password')).toBeRequired()
  })

  it('signs in with the session cookie and CSRF header', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo, init?: RequestInit) => {
      const url = String(input)
      const method = init?.method ?? 'GET'
      if (url.includes('/api/auth/me')) {
        return new Response('no session', { status: 401 })
      }
      if (url.includes('/api/auth/csrf')) {
        return json({ token: 'csrf-token', headerName: 'X-XSRF-TOKEN' })
      }
      if (url.includes('/api/auth/login') && method === 'POST') {
        return json({ username: 'demo' })
      }
      return new Response('not found', { status: 404 })
    })
    vi.stubGlobal('fetch', fetchMock)

    render(
      <MemoryRouter initialEntries={['/login']}>
        <AuthProvider>
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/companies" element={<h1>Companies</h1>} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    )

    await screen.findByLabelText('Username')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('heading', { name: 'Companies' })).toBeInTheDocument()
    const loginCall = fetchMock.mock.calls.find((call) => String(call[0]).includes('/api/auth/login'))
    expect(loginCall?.[1]).toMatchObject({
      method: 'POST',
      credentials: 'include',
    })
    expect(new Headers(loginCall?.[1]?.headers).get('X-XSRF-TOKEN')).toBe('csrf-token')
    expect(String(loginCall?.[1]?.body)).toContain('"username":"demo"')
  })

  it('keeps the form in place when sign-in is rejected', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo, init?: RequestInit) => {
        const url = String(input)
        const method = init?.method ?? 'GET'
        if (url.includes('/api/auth/me')) {
          return new Response('no session', { status: 401 })
        }
        if (url.includes('/api/auth/csrf')) {
          return json({ token: 'csrf-token', headerName: 'X-XSRF-TOKEN' })
        }
        if (url.includes('/api/auth/login') && method === 'POST') {
          return json({ detail: 'Invalid username or password.' }, 401)
        }
        return new Response('not found', { status: 404 })
      }),
    )

    render(
      <MemoryRouter initialEntries={['/login']}>
        <AuthProvider>
          <LoginPage />
        </AuthProvider>
      </MemoryRouter>,
    )

    await screen.findByLabelText('Username')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid username or password.')
    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
  })
})
