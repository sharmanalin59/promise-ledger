type Props = {
  status: string
}

function toneFor(status: string): 'ok' | 'bad' | 'mid' | 'open' {
  const value = status.toUpperCase()
  if (value === 'COMPLETED' || value === 'ACCEPTED' || value === 'EXTRACTED' || value === 'DELIVERED') {
    return 'ok'
  }
  if (value === 'FAILED' || value === 'ERROR' || value === 'MISSED' || value === 'EXPIRED') {
    return 'bad'
  }
  if (
    value === 'PENDING' ||
    value === 'REVIEW_REQUIRED' ||
    value === 'UNCERTAIN' ||
    value === 'PARTIAL' ||
    value === 'IN_PROGRESS'
  ) {
    return 'mid'
  }
  return 'open'
}

export function StatusLabel({ status }: Props) {
  return <span className={`badge badge-${toneFor(status)}`}>{status}</span>
}
