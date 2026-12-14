import { useEffect, useState } from 'react';
import { type AccountInfo, get, patch, post } from '../api';
import { Field, PageHead, Skeleton, useLoad, useToast } from '../ui';

const hours = Array.from({ length: 24 }, (_, h) => h);
const fmt = (h: number) => `${String(h).padStart(2, '0')}:00`;

export default function Settings() {
  const toast = useToast();
  const { data, refresh } = useLoad(() => get<AccountInfo>('/api/account'));
  const [name, setName] = useState('');
  const [qs, setQs] = useState(21);
  const [qe, setQe] = useState(8);
  const [accounts, setAccounts] = useState('');
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [pwError, setPwError] = useState<string | null>(null);

  useEffect(() => {
    if (!data) return;
    setName(data.account.name);
    setQs(data.account.quietStart);
    setQe(data.account.quietEnd);
    setAccounts((data.account.receivingAccounts ?? []).join(', '));
  }, [data]);

  if (!data) return <><PageHead title="Settings" /><Skeleton h={200} /></>;

  async function save() {
    try {
      const receivingAccounts = accounts.split(/[\s,]+/).map((a) => a.replace(/\D/g, '')).filter(Boolean);
      await patch('/api/account', { name, quietStart: qs, quietEnd: qe, receivingAccounts });
      toast('Settings saved');
      refresh();
    } catch (e) {
      toast((e as Error).message, true);
    }
  }

  async function changePassword() {
    setPwError(null);
    try {
      await post('/api/auth/password', { current, next });
      setCurrent('');
      setNext('');
      toast('Password changed. Other devices were logged out.');
    } catch (e) {
      setPwError((e as Error).message);
    }
  }

  return (
    <>
      <PageHead title="Settings" />
      <div className="grid grid-2">
        <div className="card stack">
          <h3>Business</h3>
          <Field label="Business name"><input className="input" value={name} onChange={(e) => setName(e.target.value)} /></Field>
          <Field label="Quiet hours" hint="No SMS go out in this window (Ethiopian time). Messages due then are sent at the end of it.">
            <div className="row">
              <select className="select" value={qs} onChange={(e) => setQs(+e.target.value)}>{hours.map((h) => <option key={h} value={h}>{fmt(h)}</option>)}</select>
              <span className="muted">to</span>
              <select className="select" value={qe} onChange={(e) => setQe(+e.target.value)}>{hours.map((h) => <option key={h} value={h}>{fmt(h)}</option>)}</select>
            </div>
          </Field>
          <Field label="Your receiving accounts (optional)" hint="Last 4 digits of the bank accounts customers pay into, e.g. 4821, 0101. Payments to other accounts are never used to confirm orders.">
            <input className="input mono" value={accounts} onChange={(e) => setAccounts(e.target.value)} placeholder="4821, 0101" />
          </Field>
          <button className="btn primary" style={{ alignSelf: 'flex-start' }} onClick={save}>Save</button>
        </div>
        <div className="card stack">
          <h3>Password</h3>
          <Field label="Current password"><input className="input" type="password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} /></Field>
          <Field label="New password" hint="At least 8 characters" error={pwError}><input className="input" type="password" autoComplete="new-password" value={next} onChange={(e) => setNext(e.target.value)} /></Field>
          <button className="btn" style={{ alignSelf: 'flex-start' }} disabled={!current || next.length < 8} onClick={changePassword}>Change password</button>
        </div>
      </div>
    </>
  );
}
