export type ExtractionStatus = 'NOT_EXTRACTED' | 'PENDING' | 'EXTRACTED' | 'FAILED'

export type TranscriptPromise = {
  id: string
  statement: string
  category: string | null
  importance: string
  timeframe: string | null
  status: string
  assessment: string
}

export type TranscriptDetail = {
  id: string
  companyId: string
  companyTicker: string
  companyName: string
  fiscalYear: number
  fiscalQuarter: number
  text: string
  createdAt: string
  extractionStatus: ExtractionStatus
  extractionError: string | null
  promises: TranscriptPromise[]
}

export type StoredTranscript = {
  id: string
  companyTicker: string
  companyName: string
  fiscalYear: number
  fiscalQuarter: number
  textLength: number
  createdAt: string
}

export type Company = {
  id: string
  name: string
  ticker: string
}

export type PromiseSummary = {
  id: string
  statement: string
  category: string | null
  importance: 'HIGH' | 'MEDIUM' | 'LOW'
  timeframe: string | null
  status: string
  assessment: string
}

export type QuarterGroup = {
  fiscalYear: number
  fiscalQuarter: number
  transcriptId: string
  extractionStatus: ExtractionStatus
  extractionError: string | null
  promises: PromiseSummary[]
}

export type CompanyLedger = {
  id: string
  name: string
  ticker: string
  quarters: QuarterGroup[]
}

export type EvidenceItem = {
  id: string
  sourceType: string
  text: string
  confidence: number | null
}

export type SourceQuote = {
  statementReferenceId: string
  exactQuote: string
  transcriptId: string
  fiscalYear: number
  fiscalQuarter: number
  speaker?: string | null
  speakerRole?: string | null
  sourceLocation?: string | null
}

export type PromiseEventItem = {
  id: string
  eventType: string
  previousTerms: string | null
  newTerms: string | null
  reason: string | null
  occurredAt: string
  quotes: SourceQuote[]
}

export type ProgressObservationItem = {
  id: string
  observedAt: string
  summary: string
  progressPercent: number | null
  quotes: SourceQuote[]
}

export type PromiseAssessmentItem = {
  id: string
  periodStart: string
  periodEnd: string
  version: number
  progress: string
  outcome: string
  lifecycleStatus: string
  explanation: string
  interpretation: string | null
  attribution: string | null
  uncertainty: string | null
  insufficientEvidence: boolean
  quotes: SourceQuote[]
  generatedAt?: string | null
  regenerationReason?: string | null
  supersededVersion?: number | null
}

export type PromiseDetail = {
  id: string
  statement: string
  sourceQuote: string | null
  category: string | null
  importance: string
  timeframe: string | null
  status: string
  assessment: string
  lifecycleStatus: string | null
  speaker: string | null
  company: Company
  transcript: {
    id: string
    fiscalYear: number
    fiscalQuarter: number
  }
  evidence: EvidenceItem[]
  events: PromiseEventItem[]
  observations: ProgressObservationItem[]
  assessments: PromiseAssessmentItem[]
  timeline?: TimelineItem[]
  promiseRelationships?: PromiseRelationshipItem[]
}

export type TimelineItem = {
  kind: string
  date: string
  datePrecision: string | null
  summary: string
  sourceId: string
}

export type PromiseRelationshipItem = {
  id: string
  relationshipType: string
  direction: string
  otherPromiseId: string
  explanation: string
  attribution: string
  reviewStatus: string
}

export type DevelopmentUpdateItem = {
  id: string
  reportedAt: string
  summary: string
  attribution: string | null
  quotes: SourceQuote[]
}

export type CompanyDevelopmentItem = {
  id: string
  developmentType: string
  status: string
  description: string
  attribution: string | null
  firstReportedDate: string | null
  updates: DevelopmentUpdateItem[]
  promises: { id: string; statement: string; relationshipType: string }[]
}

export type CompanyAssessmentItem = {
  id: string
  assessmentType: string
  periodStart: string
  periodEnd: string
  version: number
  summary: string
  businessDirection: string | null
  keyChanges: string | null
  inferredMeaning: string | null
  risks: string | null
  opportunities: string | null
  insufficientEvidence: boolean
  generatedAt?: string | null
  regenerationReason?: string | null
  triggerTranscriptId?: string | null
  supersededVersion?: number | null
  inputs?: { inputType: string; inputId: string }[]
}

export type CompanyPromiseRow = {
  id: string
  statement: string
  category: string | null
  lifecycleStatus: string
  status: string
  transcriptId: string
  fiscalYear: number
  fiscalQuarter: number
}

export type QuarterEvent = {
  id: string
  eventType: string
  promiseId: string
  promiseStatement: string
  newTerms: string | null
  occurredAt: string
}

export type QuarterObservation = {
  id: string
  promiseId: string
  promiseStatement: string
  summary: string
  observedAt: string
}

export type QuarterWorkspace = {
  companyId: string
  fiscalYear: number
  fiscalQuarter: number
  transcriptId: string | null
  extractionStatus: ExtractionStatus | null
  extractionError: string | null
  promiseEvents: QuarterEvent[]
  observations: QuarterObservation[]
  developments: CompanyDevelopmentItem[]
  assessments: CompanyAssessmentItem[]
}

export type ReconciliationDecision = {
  kind: string
  statementReferenceId: string
  outcome: string
  targetId: string | null
  candidateCount: number
  reason: string | null
  fiscalYear: number
  fiscalQuarter: number
}

export type ReconciliationScan = {
  direction: string
  transcriptId: string
  fiscalYear: number
  fiscalQuarter: number
}

export type ReconciliationRun = {
  id: string
  companyId: string
  transcriptId: string
  extractionRunId: string | null
  fiscalYear: number
  fiscalQuarter: number
  triggerReason: string
  status: string
  errorDetail: string | null
  startedAt: string | null
  finishedAt: string | null
  statementsConsidered: number
  candidatesRetrieved: number
  acceptedCount: number
  unrelatedCount: number
  uncertainCount: number
  createdCount: number
  skippedCount: number
  failureCount: number
  scans: ReconciliationScan[]
  decisions: ReconciliationDecision[]
  searchSummary: string | null
}

export type AnalystFeedbackItem = {
  id: string
  entityType: string
  entityId: string
  feedbackType: string
  body: string
  source: string
  createdAt: string
  updatedAt: string
}

export type AssessmentOverrideItem = {
  id: string
  author: string
  targetType: string
  targetId: string
  note: string | null
  progress: string | null
  outcome: string | null
  lifecycleStatus: string | null
  summary: string | null
  businessDirection: string | null
  keyChanges: string | null
  risks: string | null
  opportunities: string | null
  source: string
  createdAt: string
}

export type ApiError = {
  detail?: string
  title?: string
  status?: number
}
