import { useState } from 'react';
import readXlsxFile from 'read-excel-file';
import { type Contact, del, get, patch, post } from '../api';
import { Empty, Field, Icon, Modal, PageHead, Skeleton, Switch, useLoad, useToast } from '../ui';

export default function Contacts() {
  const toast = useToast();
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(1);
  const [adding, setAdding] = useState(false);
  const [importing, setImporting] = useState(false);
  const { data, refresh } = useLoad(
    () => get<{ contacts: Contact[]; total: number }>(`/api/contacts?page=${page}&search=${encodeURIComponent(search)}`),
    [search, page],
  );

  async function setOptOut(c: Contact, optedOut: boolean) {
    await patch(`/api/contacts/${c.id}`, { optedOut });
    refresh();
  }

  async function remove(c: Contact) {
    if (!confirm(`Delete ${c.name || c.phone}?`)) return;
    await del(`/api/contacts/${c.id}`);
    toast('Contact deleted');
    refresh();
  }

  const pages = data ? Math.max(1, Math.ceil(data.total / 50)) : 1;

  return (
    <>
      <PageHead title="Contacts" sub={data ? `${data.total} contact${data.total === 1 ? '' : 's'}` : 'Your customers'}>
        <button className="btn" onClick={() => setImporting(true)}><Icon name="upload" /> Import Excel / CSV</button>
        <button className="btn primary" onClick={() => setAdding(true)}><Icon name="plus" /> Add contact</button>
      </PageHead>
      <input className="input" style={{ maxWidth: 320, marginBottom: 14 }} placeholder="Search name or number" value={search} onChange={(e) => (setSearch(e.target.value), setPage(1))} />
      <div className="card flush">
        {!data ? (
          <div className="stack" style={{ padding: 18 }}><Skeleton /><Skeleton /></div>
        ) : data.contacts.length === 0 ? (
          <Empty title={search ? 'No match' : 'No contacts yet'} action={!search && <button className="btn primary" onClick={() => setImporting(true)}>Import from Excel</button>}>
            {!search && 'Import your customer list from Excel or CSV. Extra columns such as expiry_date become fields you can use in messages and automations.'}
          </Empty>
        ) : (
          <div className="table-wrap">
            <table>
              <thead><tr><th>Name</th><th>Phone</th><th>Fields</th><th>Receives SMS</th><th /></tr></thead>
              <tbody>
                {data.contacts.map((c) => (
                  <tr key={c.id}>
                    <td>{c.name || <span className="faint">No name</span>}</td>
                    <td className="mono small">{c.phone}</td>
                    <td className="small muted">
                      {Object.entries(c.fields).slice(0, 3).map(([k, v]) => (
                        <div key={k}><span className="faint">{k}:</span> {String(v)}</div>
                      ))}
                    </td>
                    <td><Switch on={!c.optedOutAt} onChange={(v) => setOptOut(c, !v)} label="Receives SMS" /></td>
                    <td><button className="btn ghost small" onClick={() => remove(c)} aria-label="Delete"><Icon name="trash" /></button></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
      {pages > 1 && (
        <div className="row" style={{ justifyContent: 'center', marginTop: 16 }}>
          <button className="btn small" disabled={page <= 1} onClick={() => setPage(page - 1)}>Previous</button>
          <span className="small muted mono">{page} / {pages}</span>
          <button className="btn small" disabled={page >= pages} onClick={() => setPage(page + 1)}>Next</button>
        </div>
      )}
      {adding && <AddContact onClose={() => setAdding(false)} onSaved={() => (setAdding(false), refresh())} />}
      {importing && <ImportContacts onClose={() => setImporting(false)} onDone={() => (setImporting(false), refresh())} />}
    </>
  );
}

function AddContact({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const toast = useToast();
  const [name, setName] = useState('');
  const [phone, setPhone] = useState('');
  const [extra, setExtra] = useState<{ key: string; value: string }[]>([]);
  const [error, setError] = useState<string | null>(null);

  async function save() {
    try {
      const fields = Object.fromEntries(extra.filter((f) => f.key.trim()).map((f) => [f.key.trim().replace(/\W+/g, '_'), f.value]));
      await post('/api/contacts', { name, phone, fields });
      toast('Contact saved');
      onSaved();
    } catch (e) {
      setError((e as Error).message);
    }
  }

  return (
    <Modal title="Add contact" onClose={onClose}>
      <div className="stack">
        <Field label="Name"><input className="input" value={name} onChange={(e) => setName(e.target.value)} /></Field>
        <Field label="Phone" error={error}><input className="input mono" value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="0911223344" /></Field>
        {extra.map((f, i) => (
          <div className="row" key={i}>
            <input className="input" placeholder="field, e.g. expiry_date" value={f.key} onChange={(e) => setExtra(extra.map((x, j) => (j === i ? { ...x, key: e.target.value } : x)))} />
            <input className="input" placeholder="value, e.g. 2026-12-31" value={f.value} onChange={(e) => setExtra(extra.map((x, j) => (j === i ? { ...x, value: e.target.value } : x)))} />
          </div>
        ))}
        <button className="btn small" style={{ alignSelf: 'flex-start' }} onClick={() => setExtra([...extra, { key: '', value: '' }])}><Icon name="plus" /> Add field</button>
        <button className="btn primary" onClick={save} disabled={!phone}>Save contact</button>
      </div>
    </Modal>
  );
}

type Sheet = { headers: string[]; rows: string[][] };

function parseCsv(text: string): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let cell = '';
  let quoted = false;
  for (let i = 0; i < text.length; i++) {
    const ch = text[i]!;
    if (quoted) {
      if (ch === '"' && text[i + 1] === '"') (cell += '"'), i++;
      else if (ch === '"') quoted = false;
      else cell += ch;
    } else if (ch === '"') quoted = true;
    else if (ch === ',' || ch === ';') row.push(cell), (cell = '');
    else if (ch === '\n') row.push(cell), rows.push(row), (row = []), (cell = '');
    else if (ch !== '\r') cell += ch;
  }
  if (cell || row.length) row.push(cell), rows.push(row);
  return rows.filter((r) => r.some((c) => c.trim()));
}

function cellText(v: unknown): string {
  if (v instanceof Date) return v.toISOString().slice(0, 10);
  return v === null || v === undefined ? '' : String(v).trim();
}

/** Reads the file in the browser, lets the owner say which column is the phone and which is the name. */
function ImportContacts({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const toast = useToast();
  const [sheet, setSheet] = useState<Sheet | null>(null);
  const [phoneCol, setPhoneCol] = useState(0);
  const [nameCol, setNameCol] = useState(-1);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<{ imported: number; invalidCount: number; invalid: string[] } | null>(null);

  async function load(file: File) {
    const raw: string[][] = file.name.toLowerCase().endsWith('.csv')
      ? parseCsv(await file.text())
      : (await readXlsxFile(file)).map((r) => r.map(cellText));
    const [headers = [], ...rows] = raw;
    setSheet({ headers: headers.map((h, i) => h || `Column ${i + 1}`), rows });
    const lower = headers.map((h) => h.toLowerCase());
    setPhoneCol(Math.max(0, lower.findIndex((h) => /phone|mobile|tel|ስልክ/.test(h))));
    setNameCol(lower.findIndex((h) => /name|ስም/.test(h)));
  }

  async function run() {
    if (!sheet) return;
    setBusy(true);
    try {
      const key = (h: string) => h.trim().toLowerCase().replace(/\W+/g, '_').replace(/^_|_$/g, '').slice(0, 40) || 'field';
      const rows = sheet.rows.map((r) => ({
        phone: r[phoneCol] ?? '',
        name: nameCol >= 0 ? r[nameCol] ?? '' : '',
        fields: Object.fromEntries(
          sheet.headers.map((h, i) => [key(h), r[i] ?? '']).filter((_, i) => i !== phoneCol && i !== nameCol),
        ),
      }));
      const r = await post<{ imported: number; invalidCount: number; invalid: string[] }>('/api/contacts/import', { rows });
      setResult(r);
      toast(`${r.imported} contacts imported`);
    } catch (e) {
      toast((e as Error).message, true);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal title="Import contacts" onClose={result ? onDone : onClose}>
      {result ? (
        <div className="stack">
          <p><strong className="mono">{result.imported}</strong> contacts imported or updated.</p>
          {result.invalidCount > 0 && (
            <p className="muted small">{result.invalidCount} rows skipped (not a phone number): {result.invalid.slice(0, 5).join(', ')}{result.invalidCount > 5 ? '…' : ''}</p>
          )}
          <button className="btn primary" onClick={onDone}>Done</button>
        </div>
      ) : !sheet ? (
        <div className="stack">
          <p className="muted small">
            Choose an Excel (.xlsx) or CSV file. The first row should be column names, e.g. <span className="mono">name, phone, expiry_date</span>.
            Existing numbers are updated, not duplicated.
          </p>
          <input className="input" type="file" accept=".xlsx,.csv" onChange={(e) => e.target.files?.[0] && load(e.target.files[0]).catch(() => toast('Could not read this file', true))} />
        </div>
      ) : (
        <div className="stack">
          <p className="muted small">{sheet.rows.length} rows found. Which columns are the phone number and the name?</p>
          <div className="grid grid-2">
            <Field label="Phone column">
              <select className="select" value={phoneCol} onChange={(e) => setPhoneCol(+e.target.value)}>
                {sheet.headers.map((h, i) => <option key={i} value={i}>{h}</option>)}
              </select>
            </Field>
            <Field label="Name column">
              <select className="select" value={nameCol} onChange={(e) => setNameCol(+e.target.value)}>
                <option value={-1}>(none)</option>
                {sheet.headers.map((h, i) => <option key={i} value={i}>{h}</option>)}
              </select>
            </Field>
          </div>
          <div className="code">{sheet.rows.slice(0, 3).map((r) => `${r[phoneCol] ?? ''}  ${nameCol >= 0 ? r[nameCol] ?? '' : ''}`).join('\n')}</div>
          <p className="hint">Other columns are saved as fields for templates and automations.</p>
          <button className="btn primary" disabled={busy} onClick={run}>{busy ? 'Importing…' : `Import ${sheet.rows.length} rows`}</button>
        </div>
      )}
    </Modal>
  );
}
