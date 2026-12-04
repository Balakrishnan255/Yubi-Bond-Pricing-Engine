import { useEffect, useState, type FormEvent } from 'react';
import { ConfirmDialog } from '../../components/common/ConfirmDialog';
import type {
  BondResponse,
  CreateBondRequest,
  UpdateBondRequest,
} from '../../types/bond';
import {
  COMPOUNDING_CONVENTIONS,
  COUPON_FREQUENCIES,
  COUPON_PAYMENT_RULES,
  DAY_COUNT_CONVENTIONS,
  type CompoundingConvention,
  type CouponFrequency,
  type CouponPaymentRule,
  type DayCountConvention,
} from '../../types/common';
import { formatEnumLabel, formatFractionAsPercent } from '../../utils/formatters';

interface BondFormProps {
  mode: 'create' | 'edit';
  initialBond?: BondResponse | null;
  isSubmitting: boolean;
  serverFieldErrors?: Record<string, string>;
  onCreate: (request: CreateBondRequest) => Promise<void>;
  onUpdate: (bondId: string, request: UpdateBondRequest) => Promise<void>;
  onCancel?: () => void;
}

interface FormFieldsState {
  bondId: string;
  name: string;
  issuer: string;
  currency: string;
  faceValue: string;
  issueDate: string;
  maturityDate: string;
  couponRate: string;
  couponFrequency: CouponFrequency;
  paymentRule: CouponPaymentRule;
  dayCountConvention: DayCountConvention;
  compoundingConvention: CompoundingConvention;
  paymentFrequency: CouponFrequency;
}

function fromBond(bond?: BondResponse | null): FormFieldsState {
  if (!bond) {
    return {
      bondId: '',
      name: '',
      issuer: '',
      currency: 'USD',
      faceValue: '1000.00',
      issueDate: '2025-01-01',
      maturityDate: '2030-01-01',
      couponRate: '0.05',
      couponFrequency: 'SEMIANNUAL',
      paymentRule: 'REGULAR',
      dayCountConvention: 'THIRTY_360_US',
      compoundingConvention: 'SEMIANNUAL',
      paymentFrequency: 'SEMIANNUAL',
    };
  }
  return {
    bondId: bond.bondId,
    name: bond.name,
    issuer: bond.issuer,
    currency: bond.currency,
    faceValue: String(bond.faceValue),
    issueDate: bond.issueDate,
    maturityDate: bond.maturityDate,
    couponRate: String(bond.terms.couponRate),
    couponFrequency: bond.terms.couponFrequency,
    paymentRule: bond.terms.paymentRule,
    dayCountConvention: bond.terms.dayCountConvention,
    compoundingConvention: bond.terms.compoundingConvention,
    paymentFrequency: bond.terms.paymentFrequency,
  };
}

export function BondForm({
  mode,
  initialBond,
  isSubmitting,
  serverFieldErrors = {},
  onCreate,
  onUpdate,
  onCancel,
}: BondFormProps) {
  const [form, setForm] = useState<FormFieldsState>(() => fromBond(initialBond));
  const [clientErrors, setClientErrors] = useState<Record<string, string>>({});
  const [confirmUpdateOpen, setConfirmUpdateOpen] = useState(false);

  useEffect(() => {
    setForm(fromBond(initialBond));
    setClientErrors({});
  }, [initialBond, mode]);

  const errors = { ...clientErrors, ...serverFieldErrors };

  function validate(): boolean {
    const nextErrors: Record<string, string> = {};
    if (mode === 'create') {
      if (!form.bondId.trim()) {
        nextErrors.bondId = 'Bond ID is required.';
      } else if (form.bondId.trim().length > 64) {
        nextErrors.bondId = 'Bond ID must not exceed 64 characters.';
      }
    }
    if (!form.name.trim()) {
      nextErrors.name = 'Name is required.';
    }
    if (!form.issuer.trim()) {
      nextErrors.issuer = 'Issuer is required.';
    }
    if (!/^[A-Z]{3}$/.test(form.currency.trim().toUpperCase())) {
      nextErrors.currency = 'Currency must be a 3-letter uppercase ISO-4217 code (e.g. USD).';
    }
    const face = Number(form.faceValue);
    if (!form.faceValue.trim() || Number.isNaN(face) || face <= 0) {
      nextErrors.faceValue = 'Face value must be strictly positive.';
    }
    if (!form.issueDate) {
      nextErrors.issueDate = 'Issue date is required.';
    }
    if (!form.maturityDate) {
      nextErrors.maturityDate = 'Maturity date is required.';
    } else if (form.issueDate && form.maturityDate <= form.issueDate) {
      nextErrors.maturityDate = 'Maturity date must be after issue date.';
    }
    const coupon = Number(form.couponRate);
    if (!form.couponRate.trim() || Number.isNaN(coupon) || coupon < 0) {
      nextErrors['terms.couponRate'] = 'Coupon rate (decimal fraction) must be 0 or greater.';
    }
    setClientErrors(nextErrors);
    return Object.keys(nextErrors).length === 0;
  }

  function buildTerms() {
    return {
      couponRate: Number(form.couponRate),
      couponFrequency: form.couponFrequency,
      paymentRule: form.paymentRule,
      dayCountConvention: form.dayCountConvention,
      compoundingConvention: form.compoundingConvention,
      paymentFrequency: form.paymentFrequency,
    };
  }

  async function executeSubmit() {
    const normalizedCurrency = form.currency.trim().toUpperCase();
    const commonPayload = {
      name: form.name.trim(),
      issuer: form.issuer.trim(),
      currency: normalizedCurrency,
      faceValue: Number(form.faceValue),
      issueDate: form.issueDate,
      maturityDate: form.maturityDate,
      terms: buildTerms(),
    };

    if (mode === 'create') {
      await onCreate({
        bondId: form.bondId.trim(),
        ...commonPayload,
      });
    } else if (initialBond) {
      await onUpdate(initialBond.bondId, commonPayload);
    }
  }

  function handleSubmit(e: FormEvent) {
    e.preventDefault();
    if (isSubmitting || !validate()) {
      return;
    }
    if (mode === 'edit') {
      setConfirmUpdateOpen(true);
      return;
    }
    void executeSubmit();
  }

  const couponNum = Number(form.couponRate);
  const couponPreview =
    form.couponRate.trim().length > 0 && !Number.isNaN(couponNum)
      ? formatFractionAsPercent(couponNum, 4)
      : '—';

  return (
    <>
      <form onSubmit={handleSubmit} noValidate>
        <div className="form-grid">
          <div className="form-field">
            <label htmlFor="bond-bondId">Bond Identifier</label>
            <input
              id="bond-bondId"
              type="text"
              maxLength={64}
              disabled={mode === 'edit'}
              placeholder="e.g. UST-5Y-2030"
              value={form.bondId}
              onChange={(e) => setForm({ ...form, bondId: e.target.value })}
            />
            {errors.bondId && <span className="field-error">{errors.bondId}</span>}
          </div>

          <div className="form-field">
            <label htmlFor="bond-name">Instrument Name</label>
            <input
              id="bond-name"
              type="text"
              maxLength={255}
              placeholder="e.g. US Treasury 5Y Note"
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
            />
            {errors.name && <span className="field-error">{errors.name}</span>}
          </div>

          <div className="form-field">
            <label htmlFor="bond-issuer">Issuer</label>
            <input
              id="bond-issuer"
              type="text"
              maxLength={255}
              placeholder="e.g. US Department of Treasury"
              value={form.issuer}
              onChange={(e) => setForm({ ...form, issuer: e.target.value })}
            />
            {errors.issuer && <span className="field-error">{errors.issuer}</span>}
          </div>

          <div className="form-field">
            <label htmlFor="bond-currency">Currency (ISO-4217)</label>
            <input
              id="bond-currency"
              type="text"
              maxLength={3}
              placeholder="USD"
              value={form.currency}
              onChange={(e) => setForm({ ...form, currency: e.target.value.toUpperCase() })}
            />
            {errors.currency && <span className="field-error">{errors.currency}</span>}
          </div>

          <div className="form-field">
            <label htmlFor="bond-faceValue">Face Value</label>
            <input
              id="bond-faceValue"
              type="number"
              step="0.01"
              min="0.01"
              value={form.faceValue}
              onChange={(e) => setForm({ ...form, faceValue: e.target.value })}
            />
            {errors.faceValue && <span className="field-error">{errors.faceValue}</span>}
          </div>

          <div className="form-field">
            <label htmlFor="bond-couponRate">Coupon Rate (Decimal Fraction)</label>
            <input
              id="bond-couponRate"
              type="number"
              step="0.0001"
              min="0"
              value={form.couponRate}
              onChange={(e) => setForm({ ...form, couponRate: e.target.value })}
            />
            <span className="field-hint">Example: 0.05 = 5.0000% ({couponPreview})</span>
            {(errors['terms.couponRate'] || errors.couponRate) && (
              <span className="field-error">
                {errors['terms.couponRate'] || errors.couponRate}
              </span>
            )}
          </div>

          <div className="form-field">
            <label htmlFor="bond-issueDate">Issue Date</label>
            <input
              id="bond-issueDate"
              type="date"
              value={form.issueDate}
              onChange={(e) => setForm({ ...form, issueDate: e.target.value })}
            />
            {errors.issueDate && <span className="field-error">{errors.issueDate}</span>}
          </div>

          <div className="form-field">
            <label htmlFor="bond-maturityDate">Maturity Date</label>
            <input
              id="bond-maturityDate"
              type="date"
              value={form.maturityDate}
              onChange={(e) => setForm({ ...form, maturityDate: e.target.value })}
            />
            {errors.maturityDate && (
              <span className="field-error">{errors.maturityDate}</span>
            )}
          </div>

          <div className="form-field">
            <label htmlFor="bond-couponFrequency">Coupon Frequency</label>
            <select
              id="bond-couponFrequency"
              value={form.couponFrequency}
              onChange={(e) =>
                setForm({
                  ...form,
                  couponFrequency: e.target.value as CouponFrequency,
                })
              }
            >
              {COUPON_FREQUENCIES.map((freq) => (
                <option key={freq} value={freq}>
                  {formatEnumLabel(freq)}
                </option>
              ))}
            </select>
          </div>

          <div className="form-field">
            <label htmlFor="bond-paymentFrequency">Payment Frequency</label>
            <select
              id="bond-paymentFrequency"
              value={form.paymentFrequency}
              onChange={(e) =>
                setForm({
                  ...form,
                  paymentFrequency: e.target.value as CouponFrequency,
                })
              }
            >
              {COUPON_FREQUENCIES.map((freq) => (
                <option key={freq} value={freq}>
                  {formatEnumLabel(freq)}
                </option>
              ))}
            </select>
          </div>

          <div className="form-field">
            <label htmlFor="bond-paymentRule">Coupon Payment Rule</label>
            <select
              id="bond-paymentRule"
              value={form.paymentRule}
              onChange={(e) =>
                setForm({
                  ...form,
                  paymentRule: e.target.value as CouponPaymentRule,
                })
              }
            >
              {COUPON_PAYMENT_RULES.map((rule) => (
                <option key={rule} value={rule}>
                  {formatEnumLabel(rule)}
                </option>
              ))}
            </select>
          </div>

          <div className="form-field">
            <label htmlFor="bond-dayCount">Day-Count Convention</label>
            <select
              id="bond-dayCount"
              value={form.dayCountConvention}
              onChange={(e) =>
                setForm({
                  ...form,
                  dayCountConvention: e.target.value as DayCountConvention,
                })
              }
            >
              {DAY_COUNT_CONVENTIONS.map((dc) => (
                <option key={dc} value={dc}>
                  {formatEnumLabel(dc)}
                </option>
              ))}
            </select>
          </div>

          <div className="form-field">
            <label htmlFor="bond-compounding">Compounding Convention</label>
            <select
              id="bond-compounding"
              value={form.compoundingConvention}
              onChange={(e) =>
                setForm({
                  ...form,
                  compoundingConvention: e.target.value as CompoundingConvention,
                })
              }
            >
              {COMPOUNDING_CONVENTIONS.map((cc) => (
                <option key={cc} value={cc}>
                  {formatEnumLabel(cc)}
                </option>
              ))}
            </select>
          </div>
        </div>

        <div className="button-row-end" style={{ marginTop: 18 }}>
          {onCancel && (
            <button
              type="button"
              className="secondary-button"
              onClick={onCancel}
              disabled={isSubmitting}
            >
              Cancel
            </button>
          )}
          <button type="submit" className="primary-button" disabled={isSubmitting}>
            {isSubmitting
              ? mode === 'create'
                ? 'Creating Bond...'
                : 'Saving Changes...'
              : mode === 'create'
                ? 'Create Bond'
                : 'Update Bond'}
          </button>
        </div>
      </form>

      <ConfirmDialog
        open={confirmUpdateOpen}
        title="Confirm Bond Update"
        description={`Update contractual terms for "${form.bondId}"? Future valuations will use the updated terms while historical valuation records remain unchanged.`}
        confirmLabel="Save Update"
        isBusy={isSubmitting}
        onCancel={() => setConfirmUpdateOpen(false)}
        onConfirm={() => {
          setConfirmUpdateOpen(false);
          void executeSubmit();
        }}
      />
    </>
  );
}
