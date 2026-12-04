interface PaginationControlsProps {
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
  onPageChange: (nextPage: number) => void;
  disabled?: boolean;
}

export function PaginationControls({
  page,
  totalElements,
  totalPages,
  last,
  onPageChange,
  disabled = false,
}: PaginationControlsProps) {
  const displayTotalPages = Math.max(totalPages, 1);

  return (
    <div className="pagination-bar">
      <span className="pagination-summary">
        Page <strong>{page + 1}</strong> of <strong>{displayTotalPages}</strong> &middot;{' '}
        <strong>{totalElements}</strong> total record{totalElements === 1 ? '' : 's'}
      </span>
      <div className="pagination-actions">
        <button
          type="button"
          className="secondary-button"
          disabled={disabled || page <= 0}
          onClick={() => onPageChange(page - 1)}
        >
          Previous
        </button>
        <button
          type="button"
          className="secondary-button"
          disabled={disabled || last || page + 1 >= displayTotalPages}
          onClick={() => onPageChange(page + 1)}
        >
          Next
        </button>
      </div>
    </div>
  );
}
