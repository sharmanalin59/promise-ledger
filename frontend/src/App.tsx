import type { ReactNode } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import { AuthProvider, useAuth } from './auth/AuthContext'
import { ActivityPage, CompanyActivityPage } from './pages/ActivityPage'
import { CompaniesPage } from './pages/CompaniesPage'
import { CompanyPage } from './pages/CompanyPage'
import {
  CompanyDevelopmentsPage,
  CompanyPromisesPage,
  CompanyResearchPage,
  CompanyTranscriptsPage,
} from './pages/CompanySections'
import { DevelopmentPage } from './pages/DevelopmentPage'
import { LoginPage } from './pages/LoginPage'
import { PromisePage } from './pages/PromisePage'
import { QuarterPage } from './pages/QuarterPage'
import { TranscriptPage } from './pages/TranscriptPage'
import { UploadTranscriptPage } from './pages/UploadTranscriptPage'
import { StatePanel } from './components/StatePanel'

function Protected({ children }: { children: ReactNode }) {
  const { username, loading } = useAuth()
  if (loading) {
    return <StatePanel title="Loading" message="Checking your session…" />
  }
  if (!username) {
    return <Navigate to="/login" replace state={{ from: window.location.pathname }} />
  }
  return children
}

export default function App() {
  return (
    <AuthProvider>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route
          path="/companies"
          element={
            <Protected>
              <CompaniesPage />
            </Protected>
          }
        />
        <Route
          path="/activity"
          element={
            <Protected>
              <ActivityPage />
            </Protected>
          }
        />
        <Route
          path="/companies/:companyId/activity"
          element={
            <Protected>
              <CompanyActivityPage />
            </Protected>
          }
        />
        <Route
          path="/companies/:companyId/promises"
          element={
            <Protected>
              <CompanyPromisesPage />
            </Protected>
          }
        />
        <Route
          path="/companies/:companyId/research"
          element={
            <Protected>
              <CompanyResearchPage />
            </Protected>
          }
        />
        <Route
          path="/companies/:companyId/transcripts"
          element={
            <Protected>
              <CompanyTranscriptsPage />
            </Protected>
          }
        />
        <Route
          path="/companies/:companyId/developments"
          element={
            <Protected>
              <CompanyDevelopmentsPage />
            </Protected>
          }
        />
        <Route
          path="/companies/:companyId/quarters/:fiscalYear/:fiscalQuarter"
          element={
            <Protected>
              <QuarterPage />
            </Protected>
          }
        />
        <Route
          path="/companies/:companyId/developments/:developmentId"
          element={
            <Protected>
              <DevelopmentPage />
            </Protected>
          }
        />
        <Route
          path="/companies/:companyId"
          element={
            <Protected>
              <CompanyPage />
            </Protected>
          }
        />
        <Route
          path="/transcripts/upload"
          element={
            <Protected>
              <UploadTranscriptPage />
            </Protected>
          }
        />
        <Route
          path="/transcripts/:transcriptId"
          element={
            <Protected>
              <TranscriptPage />
            </Protected>
          }
        />
        <Route
          path="/promises/:promiseId"
          element={
            <Protected>
              <PromisePage />
            </Protected>
          }
        />
        <Route path="*" element={<Navigate to="/companies" replace />} />
      </Routes>
    </AuthProvider>
  )
}
