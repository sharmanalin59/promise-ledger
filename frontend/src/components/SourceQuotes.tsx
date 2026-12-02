import { Link } from 'react-router-dom'
import type { SourceQuote } from '../api/types'

export function SourceQuotes({ quotes }: { quotes: SourceQuote[] }) {
  if (quotes.length === 0) {
    return <p className="muted">No source quote is stored for this record.</p>
  }
  return (
    <ul className="quote-list">
      {quotes.map((quote) => (
        <li key={quote.statementReferenceId}>
          <blockquote className="source-quote">{quote.exactQuote}</blockquote>
          <p className="muted">
            Source{' '}
            <Link to={`/transcripts/${quote.transcriptId}`}>
              FY{quote.fiscalYear} Q{quote.fiscalQuarter}
            </Link>
            {quote.speaker ? ` · ${quote.speaker}` : ''}
            {quote.speakerRole ? ` · ${quote.speakerRole}` : ''}
            {quote.sourceLocation ? ` · ${quote.sourceLocation}` : ''}
          </p>
        </li>
      ))}
    </ul>
  )
}
