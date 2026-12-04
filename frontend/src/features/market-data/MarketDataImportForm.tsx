import { useState, type ChangeEvent, type FormEvent } from 'react';

interface MarketDataImportFormProps {
  isImporting: boolean;
  onImportFile: (file: File) => Promise<void>;
  onImportJson: (sourceFile: string, csvContent: string) => Promise<void>;
}

const SAMPLE_CSV_TEMPLATE = `observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
OBS-USD-1Y,2025-01-01,UST-1Y,USD,2026-01-01,1Y,0.0425
OBS-USD-5Y,2025-01-01,UST-5Y,USD,2030-01-01,5Y,0.0450
OBS-USD-10Y,2025-01-01,UST-10Y,USD,2035-01-01,10Y,0.0480`;

export function MarketDataImportForm({
  isImporting,
  onImportFile,
  onImportJson,
}: MarketDataImportFormProps) {
  const [importMode, setImportMode] = useState<'FILE' | 'JSON'>('FILE');
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [sourceFile, setSourceFile] = useState('market-curve.csv');
  const [csvContent, setCsvContent] = useState('');
  const [localError, setLocalError] = useState<string | null>(null);

  function handleFileChange(e: ChangeEvent<HTMLInputElement>) {
    setLocalError(null);
    const file = e.target.files?.[0] ?? null;
    setSelectedFile(file);
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    if (isImporting) {
      return;
    }
    setLocalError(null);

    if (importMode === 'FILE') {
      if (!selectedFile) {
        setLocalError('Select a CSV file before importing.');
        return;
      }
      if (selectedFile.size === 0) {
        setLocalError('The selected CSV file is empty.');
        return;
      }
      await onImportFile(selectedFile);
      return;
    }

    if (!sourceFile.trim()) {
      setLocalError('Source file name is required.');
      return;
    }
    if (!csvContent.trim()) {
      setLocalError('CSV content must not be blank.');
      return;
    }
    await onImportJson(sourceFile.trim(), csvContent);
  }

  return (
    <form onSubmit={handleSubmit} noValidate>
      <div className="tab-strip" role="tablist" aria-label="Import Format">
        <button
          type="button"
          role="tab"
          aria-selected={importMode === 'FILE'}
          className={`tab-button ${importMode === 'FILE' ? 'tab-button-active' : ''}`}
          onClick={() => {
            setImportMode('FILE');
            setLocalError(null);
          }}
        >
          CSV File Upload (Multipart)
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={importMode === 'JSON'}
          className={`tab-button ${importMode === 'JSON' ? 'tab-button-active' : ''}`}
          onClick={() => {
            setImportMode('JSON');
            setLocalError(null);
          }}
        >
          Raw CSV Content (JSON)
        </button>
      </div>

      <p className="field-hint" style={{ marginTop: 10 }}>
        Required CSV header:{' '}
        <code>
          observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
        </code>
        . All CSV parsing and all-or-nothing row validation execute strictly on the backend.
      </p>

      {importMode === 'FILE' ? (
        <div className="form-field" style={{ marginTop: 12 }}>
          <label htmlFor="market-csv-file">Market Data CSV File</label>
          <input
            id="market-csv-file"
            type="file"
            accept=".csv,text/csv"
            disabled={isImporting}
            onChange={handleFileChange}
          />
          {selectedFile && (
            <span className="field-hint">
              Selected: <strong>{selectedFile.name}</strong> ({selectedFile.size} bytes)
            </span>
          )}
        </div>
      ) : (
        <div className="form-grid" style={{ marginTop: 12 }}>
          <div className="form-field">
            <label htmlFor="market-sourceFile">Source File Label</label>
            <input
              id="market-sourceFile"
              type="text"
              maxLength={512}
              disabled={isImporting}
              value={sourceFile}
              onChange={(e) => setSourceFile(e.target.value)}
            />
          </div>
          <div className="form-field form-field-full">
            <div className="label-action-row">
              <label htmlFor="market-csvContent">CSV Content</label>
              <button
                type="button"
                className="text-button"
                onClick={() => setCsvContent(SAMPLE_CSV_TEMPLATE)}
              >
                Insert Sample Format
              </button>
            </div>
            <textarea
              id="market-csvContent"
              rows={6}
              disabled={isImporting}
              placeholder={SAMPLE_CSV_TEMPLATE}
              value={csvContent}
              onChange={(e) => setCsvContent(e.target.value)}
            />
          </div>
        </div>
      )}

      {localError && <div className="field-error" style={{ marginTop: 8 }}>{localError}</div>}

      <div className="button-row-end" style={{ marginTop: 16 }}>
        <button type="submit" className="primary-button" disabled={isImporting}>
          {isImporting ? 'Importing Snapshot...' : 'Import Market Data'}
        </button>
      </div>
    </form>
  );
}
