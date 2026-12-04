import { useEffect, useState, type FormEvent } from 'react';
import { EmptyState } from '../components/common/EmptyState';
import { FeedbackBanner } from '../components/common/FeedbackBanner';
import { LoadingState } from '../components/common/LoadingState';
import {
  createDefaultValuationState,
  useCatalogAndSnapshots,
  validateValuationState,
  ValuationInputFields,
  type ValuationFormState,
} from '../features/pricing/ValuationInputFields';
import { ValuationResultPanel } from '../features/pricing/ValuationResultPanel';
import { ApiClientError } from '../services/apiClient';
import { valuateBond } from '../services/pricingService';
import type { BondValuationResponse } from '../types/pricing';

interface PricingPageProps {
  initialBondId?: string | null;
  onValuationCompleted?: (result: BondValuationResponse) => void;
}

export function PricingPage({
  initialBondId,
  onValuationCompleted,
}: PricingPageProps) {
  const { bonds, snapshots, loading: isLoadingCatalog, loadError } = useCatalogAndSnapshots();
  const [formState, setFormState] = useState<ValuationFormState>(() =>
    createDefaultValuationState(initialBondId ?? '')
  );
  const [clientErrors, setClientErrors] = useState<Record<string, string>>({});
  const [isCalculating, setIsCalculating] = useState(false);
  const [result, setResult] = useState<BondValuationResponse | null>(null);
  const [apiError, setApiError] = useState<{
    message: string;
    fieldErrors?: Record<string, string>;
  } | null>(null);

  useEffect(() => {
    if (initialBondId) {
      setFormState((prev) => ({ ...prev, bondId: initialBondId }));
    }
  }, [initialBondId]);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    if (isCalculating) {
      return;
    }

    const { request, errors } = validateValuationState(formState);
    setClientErrors(errors);
    if (!request) {
      return;
    }

    setIsCalculating(true);
    setApiError(null);
    try {
      const response = await valuateBond(request);
      setResult(response);
      onValuationCompleted?.(response);
    } catch (error) {
      const apiErr = error instanceof ApiClientError ? error : null;
      setApiError({
        message: apiErr?.message ?? 'Bond valuation failed.',
        fieldErrors: apiErr?.fieldErrors,
      });
    } finally {
      setIsCalculating(false);
    }
  }

  return (
    <div className="page-stack">
      {loadError && <FeedbackBanner variant="warning" message={loadError} />}

      {apiError && (
        <FeedbackBanner
          variant="error"
          message={apiError.message}
          fieldErrors={apiError.fieldErrors}
          onDismiss={() => setApiError(null)}
        />
      )}

      <section className="card">
        <h2 className="card-title">Valuation Parameters</h2>
        <p className="muted-text">
          All clean price, accrued interest, dirty price, and present-value discounting trace
          calculations execute exclusively in the BondX Java pricing engine.
        </p>

        {isLoadingCatalog ? (
          <LoadingState label="Loading catalog bonds and market snapshots..." />
        ) : bonds.length === 0 ? (
          <EmptyState
            title="No Bonds Available to Value"
            description="Create at least one bond in the Bond Catalog before running valuations."
          />
        ) : (
          <form onSubmit={handleSubmit} noValidate>
            <ValuationInputFields
              idPrefix="pricing"
              value={formState}
              onChange={setFormState}
              bonds={bonds}
              snapshots={snapshots}
              showPersistToggle
              fieldErrors={{ ...clientErrors, ...(apiError?.fieldErrors ?? {}) }}
            />

            <div className="button-row-end" style={{ marginTop: 18 }}>
              <button
                type="submit"
                className="primary-button"
                disabled={isCalculating}
              >
                {isCalculating ? 'Calculating Price...' : 'Calculate Bond Price'}
              </button>
            </div>
          </form>
        )}
      </section>

      {isCalculating && <LoadingState label="Running high-precision pricing engine..." />}

      {!isCalculating && result && <ValuationResultPanel valuation={result} />}
    </div>
  );
}
