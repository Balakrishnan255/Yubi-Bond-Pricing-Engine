interface FeedbackBannerProps {
  variant: 'error' | 'success' | 'info' | 'warning';
  title?: string;
  message: string;
  fieldErrors?: Record<string, string>;
  onDismiss?: () => void;
}

export function FeedbackBanner({
  variant,
  title,
  message,
  fieldErrors,
  onDismiss,
}: FeedbackBannerProps) {
  const entries = fieldErrors ? Object.entries(fieldErrors) : [];

  return (
    <div
      className={`feedback-banner feedback-${variant}`}
      role={variant === 'error' || variant === 'warning' ? 'alert' : 'status'}
    >
      <div className="feedback-header">
        <div>
          {title && <div className="feedback-title">{title}</div>}
          <div className="feedback-message">{message}</div>
        </div>
        {onDismiss && (
          <button
            type="button"
            className="text-button"
            onClick={onDismiss}
            aria-label="Dismiss message"
          >
            Dismiss
          </button>
        )}
      </div>

      {entries.length > 0 && (
        <ul className="feedback-field-list">
          {entries.map(([field, detail]) => (
            <li key={field}>
              <code>{field}</code>: {detail}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
