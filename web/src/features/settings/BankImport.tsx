// Importing a file from any bank or card: RudWallet reads it by itself where
// it can, the user checks a few rows, and only if they look wrong is asked,
// one column at a time, where the date, the amount and the description are.
// The answer is remembered for the next file like it.
import { useState, type FormEvent } from 'react';
import { api, errorMessage, type BankFormat, type BankPreview, type ImportResult } from '../../api';
import { serverText, t, tn, type Key } from '../../i18n';
import { locale } from '../../language';
import { useWallet } from '../../wallet';
import { FileRows, ImportCategories, ImportOutlookCard, ImportSummary, categoryChoices, importsChanged, suggestedChoices, type Choices } from './ImportCategories';
import { ImportAccount, accountChoices } from './ImportAccount';
import { useRecheck } from './useRecheck';

/** A built-in import a bank's file can turn out to be for. */
export type BuiltInSource = NonNullable<BankPreview['source']>;

const builtInNames: Record<BuiltInSource, string> = {
  paypay: 'PayPay',
  mufg: 'MUFG',
  vpass: 'Vpass',
  budgetbakers: 'BudgetBakers',
};

/** The way of paying a bank's file is, in its preview. */
const fileMethod = 'file';

/** A question of the set-up: which column holds what. */
type Step = 'date' | 'amount' | 'out' | 'in' | 'description';

const stepQuestion: Record<Step, Key> = {
  date: 'Tap the column with the dates.',
  amount: 'Tap the column with the amounts.',
  out: 'Tap the column with the money that went out.',
  in: 'Tap the column with the money that came in.',
  description: 'Tap the column that says what each one was.',
};

/** What column i has been said to hold, before step: its label, or null. */
function columnRole(f: BankFormat, step: Step, i: number): Key | null {
  const order: Step[] = ['date', 'amount', 'out', 'in', 'description'];
  const before = (s: Step) => order.indexOf(s) < order.indexOf(step);
  if (f.date === i && before('date')) return 'Date';
  if (f.amount === i && step === 'description') return 'Amount';
  if (f.out === i && (step === 'in' || step === 'description')) return 'Money out';
  if (f.in === i && step === 'description') return 'Money in';
  return null;
}

/** Reads a file as text: UTF-8 or UTF-16 if it is, else Shift_JIS for a wallet in yen, else Windows-1252. */
async function readText(file: File, currency: string): Promise<string> {
  const bytes = new Uint8Array(await file.arrayBuffer());
  if (bytes[0] === 0xff && bytes[1] === 0xfe) return new TextDecoder('utf-16le').decode(bytes);
  if (bytes[0] === 0xfe && bytes[1] === 0xff) return new TextDecoder('utf-16be').decode(bytes);
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes);
  } catch {
    return new TextDecoder(currency === 'JPY' ? 'shift_jis' : 'windows-1252').decode(bytes);
  }
}

/** A date such as 03/04/2026 read both ways, for asking which it is; null if it isn't one. */
function bothWays(s: string): { dmy: string; mdy: string } | null {
  const m = /^\s*(\d{1,2})[./-](\d{1,2})[./-](\d{2}|\d{4})\b/.exec(s);
  if (!m) return null;
  const a = Number(m[1]);
  const b = Number(m[2]);
  let y = Number(m[3]);
  if (y < 100) y += 2000;
  if (a > 12 || b > 12 || a === b) return null;
  const show = (day: number, month: number) => new Date(y, month - 1, day).toLocaleDateString(locale(), { day: 'numeric', month: 'long', year: 'numeric' });
  return { dmy: show(a, b), mdy: show(b, a) };
}

export function BankImport({ onSource }: { onSource: (source: BuiltInSource) => void }) {
  const w = useWallet();
  const [csv, setCsv] = useState('');
  const [preview, setPreview] = useState<BankPreview | null>(null);
  const [format, setFormat] = useState<BankFormat | null>(null);
  // file: choosing one; setup: saying where things are; check: do these rows look right; review: account and categories.
  const [stage, setStage] = useState<'file' | 'setup' | 'check' | 'review'>('file');
  // The file is one RudWallet has its own import for.
  const [builtIn, setBuiltIn] = useState<BuiltInSource | null>(null);
  const [step, setStep] = useState<Step>('date');
  const [choice, setChoice] = useState(0);
  const [newName, setNewName] = useState('');
  const [cats, setCats] = useState<Choices>({});
  const [result, setResult] = useState<ImportResult | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [fileKey, setFileKey] = useState(0);
  const [checking, setChecking] = useState(false);
  const accountsChosen = () => accountChoices({ [fileMethod]: choice }, { [fileMethod]: newName });
  const recheck = useRecheck(stage === 'review', [choice, newName], async () => {
    setChecking(true);
    try {
      const p = await api.previewBank(csv, format, accountsChosen(), []);
      return () => setPreview((cur) => cur && { ...cur, new: p.new, duplicates: p.duplicates, matched: p.matched, skipped: p.skipped, file_rows: p.file_rows });
    } finally {
      setChecking(false);
    }
  });

  function reset() {
    setCsv('');
    setPreview(null);
    setFormat(null);
    setStage('file');
    setFileKey((k) => k + 1);
  }

  /** Takes in a preview: its format, and the account and categories it suggests. */
  function show(p: BankPreview) {
    recheck.skipNext();
    setPreview(p);
    setFormat(p.format);
    const m = p.methods[0];
    setChoice(m?.account_id ?? 0);
    setNewName(m?.new_name ?? '');
    setCats(suggestedChoices(p.categories));
  }

  async function read(file: File) {
    setBusy(true);
    setError('');
    setResult(null);
    setBuiltIn(null);
    try {
      const text = await readText(file, w.settings.currency);
      const p = await api.previewBank(text, null, [], []);
      setBuiltIn(p.source ?? null);
      if (p.source) {
        setFileKey((k) => k + 1);
        return;
      }
      setCsv(text);
      show(p);
      if (p.records === 0) {
        setStep('date');
        setStage('setup');
      } else {
        setStage(p.file.saved ? 'review' : 'check');
      }
    } catch (err) {
      setError(errorMessage(err));
      setFileKey((k) => k + 1);
    } finally {
      setBusy(false);
    }
  }

  /** Reads the file again by f, then shows what it read. */
  async function readAs(f: BankFormat) {
    setFormat(f);
    setBusy(true);
    setError('');
    try {
      const p = await api.previewBank(csv, f, [], []);
      show(p);
      setStage('check');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  /** The answer to the set-up's question: column i, or -1 for none. */
  function pick(i: number) {
    if (!format) return;
    const f = { ...format };
    switch (step) {
      case 'date':
        f.date = i;
        setFormat(f);
        setStep('amount');
        return;
      case 'amount':
        f.amount = i;
        f.out = -1;
        f.in = -1;
        setFormat(f);
        setStep('description');
        return;
      case 'out':
        f.out = i;
        f.amount = -1;
        setFormat(f);
        setStep('in');
        return;
      case 'in':
        f.in = i;
        setFormat(f);
        setStep('description');
        return;
      case 'description':
        f.description = i;
        setFormat(f);
        readAs(f);
    }
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!format || !preview) return;
    setBusy(true);
    setError('');
    try {
      setResult(await api.importBank(csv, format, accountsChosen(), categoryChoices(preview.categories, cats)));
      reset();
      importsChanged();
      await w.refresh();
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  const accounts = w.accounts.filter((a) => !a.archived || a.id === choice);
  const file = preview?.file;
  const firstDate = file && format && format.date >= 0 ? file.sample.map((r) => bothWays(r[format.date] ?? '')).find((d) => d) : null;
  return (
    <div className="card stack">
      <h2>{t('Another bank or card')}</h2>
      {stage === 'file' && (
        <>
          <p className="small muted">{t("On your bank's or card's website, download your transactions as a CSV file. RudWallet reads it, shows you a few rows to check, and remembers how for next time.")}</p>
          <label className="field">
            {t('CSV file')}
            <input key={fileKey} type="file" accept=".csv,.txt,text/csv,text/plain" disabled={busy} onChange={(e) => e.target.files?.[0] && read(e.target.files[0])} />
          </label>
        </>
      )}

      {stage === 'setup' && file && format && (
        <div className="stack bank-setup">
          <p className="bank-question">{t(stepQuestion[step])}</p>
          <div className="bank-table-wrap">
            <table className="bank-table">
              <thead>
                <tr>
                  {file.columns.map((c, i) => {
                    const role = columnRole(format, step, i);
                    return (
                      <th key={i} className={role ? 'picked' : undefined}>
                        <button type="button" className="bank-col" disabled={busy} onClick={() => pick(i)}>
                          {c || '·'}
                          {role && <span className="bank-role">{t(role)}</span>}
                        </button>
                      </th>
                    );
                  })}
                </tr>
              </thead>
              <tbody>
                {file.sample.slice(0, 4).map((r, j) => (
                  <tr key={j}>
                    {file.columns.map((_, i) => (
                      <td key={i} onClick={() => !busy && pick(i)}>
                        {r[i] ?? ''}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="row end">
            {step === 'amount' && (
              <button type="button" className="link" onClick={() => setStep('out')}>
                {t('Money out and money in are in separate columns')}
              </button>
            )}
            {step === 'description' && (
              <button type="button" className="secondary" disabled={busy} onClick={() => pick(-1)}>
                {t('There isn’t one')}
              </button>
            )}
            <button type="button" className="secondary" onClick={reset} disabled={busy}>
              {t('Cancel')}
            </button>
          </div>
        </div>
      )}

      {stage === 'check' && preview && format && (
        <div className="stack">
          <p className="bank-question">{t('Does RudWallet read your file right?')}</p>
          {preview.records > 0 ? (
            <ul className="bank-read">
              {preview.file_rows.slice(0, 4).map((r, i) => (
                <li key={i}>
                  <span className="grow stack tight">
                    <span>{r.payee || '—'}</span>
                    <span className="small muted">{new Date(r.occurred_at).toLocaleDateString(locale(), { day: 'numeric', month: 'long', year: 'numeric' })}</span>
                  </span>
                  <span className={`amount ${r.kind === 'expense' ? 'out' : 'in'}`}>{w.money(r.kind === 'expense' ? -r.amount : r.amount, true)}</span>
                </li>
              ))}
            </ul>
          ) : (
            <p className="notice warn small">{t('No records were found in the file. Check the date’s and the amount’s columns.')}</p>
          )}
          {file?.dates_ambiguous && firstDate && (
            <fieldset className="chip-pick">
              <legend>{t('Which date is the first one?')}</legend>
              <div className="segmented" role="radiogroup">
                {(['dmy', 'mdy'] as const).map((o) => (
                  <label key={o} className={format.date_order === o ? 'on' : ''}>
                    <input type="radio" name="date-order" checked={format.date_order === o} disabled={busy} onChange={() => readAs({ ...format, date_order: o })} />
                    {firstDate[o]}
                  </label>
                ))}
              </div>
            </fieldset>
          )}
          {file?.one_sign && format.amount >= 0 && (
            <fieldset className="chip-pick">
              <legend>{t('The amounts in this file are')}</legend>
              <div className="segmented" role="radiogroup">
                {[true, false].map((o) => (
                  <label key={String(o)} className={format.out_positive === o ? 'on' : ''}>
                    <input type="radio" name="out-positive" checked={format.out_positive === o} disabled={busy} onChange={() => readAs({ ...format, out_positive: o })} />
                    {o ? t('Money spent') : t('Money received')}
                  </label>
                ))}
              </div>
            </fieldset>
          )}
          <div className="row end">
            <button
              type="button"
              className="secondary"
              disabled={busy}
              onClick={() => {
                setStep('date');
                setStage('setup');
              }}
            >
              {t('No, show RudWallet')}
            </button>
            <button type="button" disabled={busy || preview.records === 0} onClick={() => setStage('review')}>
              {t('Yes, that’s right')}
            </button>
          </div>
        </div>
      )}

      {stage === 'review' && preview && (
        <form className="stack" onSubmit={submit}>
          <ImportOutlookCard outlook={preview} from={preview.from} to={preview.to} checking={checking} />
          <ImportAccount
            label={
              <>
                {t('Account')}
                <span className="muted small"> · {tn(preview.records, '{n} record', '{n} records')}</span>
              </>
            }
            accounts={accounts}
            value={choice}
            onChange={setChoice}
            newName={newName}
            onNewName={setNewName}
          />
          {preview.categories.length > 0 && (
            <>
              <p>{t("Choose a category for each shop. A shop's category is remembered, so its next payments are sorted too.")}</p>
              <ImportCategories groups={preview.categories} newCategories={preview.new_categories} choices={cats} onChange={setCats} by="shop" />
            </>
          )}
          {preview.problems.length > 0 && (
            <div className="notice warn small">
              {t("These rows can't be read and will be left out:")}
              <ul>
                {preview.problems.map((p) => (
                  <li key={p}>{serverText(p)}</li>
                ))}
              </ul>
            </div>
          )}
          <FileRows rows={preview.file_rows} localDays />
          <div className="row end import-actions">
            <button type="button" className="secondary" onClick={reset} disabled={busy}>
              {t('Cancel')}
            </button>
            <button type="submit" disabled={busy || (preview.new === 0 && !checking)}>
              {busy ? t('Importing…') : preview.new === 0 ? t('Nothing to import') : tn(preview.new, 'Import {n} record', 'Import {n} records')}
            </button>
          </div>
        </form>
      )}

      {builtIn && (
        <div className="notice small stack tight">
          <p>{t('This is a {name} file. RudWallet has its own import for it, which reads more from it.', { name: builtInNames[builtIn] })}</p>
          <div className="row end">
            <button type="button" onClick={() => onSource(builtIn)}>
              {t('Import it there')}
            </button>
          </div>
        </div>
      )}
      {busy && stage === 'file' && <p className="muted">{t('Reading the file…')}</p>}
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {result && <ImportSummary result={result} />}
    </div>
  );
}

