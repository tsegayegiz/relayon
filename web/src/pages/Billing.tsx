import { useState } from 'react';
import { get, nf, post, when } from '../api';
import { CopyButton, Field, PageHead, Pill, Skeleton, useLoad, useToast } from '../ui';

interface BillingInfo {
  enabled: boolean;
  payTo: { phone: string; name: string } | null;
  current: { plan: string; planExpiresAt: string | null; monthlyQuota: number };
  plans: { id: string; name: string; monthlyQuota: number; priceEtb: number; devices: number }[];
  payments: { reference: string; amount: string; plan: string; months: number; verifiedAt: string }[];
  pending: { reference: string; status: string; lastError: string | null; createdAt: string }[];
}

type Result = { state: 'passed'; expiresAt: string } | { state: 'checking' | 'refused' | 'unavailable'; message: string };

export default function Billing() {
  const toast = useToast();
  const { data, refresh } = useLoad(() => get<BillingInfo>('/api/billing'));
  const [plan, setPlan] = useState('starter');
  const [months, setMonths] = useState(1);
  const [input, setInput] = useState('');
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<Result | null>(null);

  if (!data) return <><PageHead title="Billing" /><Skeleton h={200} /></>;
  const chosen = data.plans.find((p) => p.id === plan);
  const total = (chosen?.priceEtb ?? 0) * months;
  const expired = data.current.planExpiresAt && new Date(data.current.planExpiresAt) < new Date();

  async function verify() {
    setBusy(true);
    setResult(null);
    try {
      const r = await post<Result>('/api/billing/verify', { input, plan, months });
      setResult(r);
      if (r.state === 'passed') {
        toast('Payment confirmed. Your plan is active.');
        setInput('');
        refresh();
      }
    } catch (e) {
      toast((e as Error).message, true);
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <PageHead title="Billing" sub="Pay by telebirr. Your plan starts as soon as the payment is confirmed, automatically." />

      <div className="card row between wrap" style={{ marginBottom: 14 }}>
        <div>
          <div className="label">Current plan</div>
          <h2 style={{ marginTop: 6 }}>{data.current.plan === 'trial' ? 'Free trial' : data.plans.find((p) => p.id === data.current.plan)?.name ?? data.current.plan}</h2>
          <p className="muted small">{nf.format(data.current.monthlyQuota)} SMS per month{data.current.planExpiresAt ? ` · ${expired ? 'expired' : 'renews by'} ${when(data.current.planExpiresAt)}` : ''}</p>
        </div>
        {expired ? <Pill tone="error">Expired</Pill> : data.current.plan === 'trial' ? <Pill>Trial</Pill> : <Pill tone="ok">Active</Pill>}
      </div>

      <div className="grid grid-2">
        {data.plans.map((p) => (
          <button key={p.id} className="card" onClick={() => setPlan(p.id)}
            style={{ textAlign: 'left', cursor: 'pointer', color: 'inherit', font: 'inherit', borderColor: plan === p.id ? 'var(--ink)' : undefined }}>
            <div className="row between"><h3>{p.name}</h3>{plan === p.id && <Pill tone="ok">Selected</Pill>}</div>
            <div className="mono" style={{ fontSize: 30, fontWeight: 700, margin: '10px 0 4px' }}>{nf.format(p.priceEtb)} <span className="faint" style={{ fontSize: 15 }}>ETB / month</span></div>
            <p className="muted small">{nf.format(p.monthlyQuota)} SMS per month · {p.devices} phone{p.devices > 1 ? 's' : ''} · API & automations</p>
          </button>
        ))}
      </div>

      <div className="card stack" style={{ marginTop: 14 }}>
        <h3>Pay with telebirr</h3>
        {!data.enabled || !data.payTo ? (
          <p className="muted">Online payment is being set up. Contact us and we’ll activate your plan.</p>
        ) : (
          <>
            <div className="row wrap">
              <span className="muted small">Months:</span>
              <div className="chips">{[1, 3, 6, 12].map((m) => <button key={m} className={`chip ${months === m ? 'on' : ''}`} onClick={() => setMonths(m)}>{m}</button>)}</div>
            </div>
            <ol className="muted" style={{ margin: 0, paddingLeft: 20, lineHeight: 1.9 }}>
              <li>Send <strong className="mono" style={{ color: 'var(--ink)' }}>{nf.format(total)} ETB</strong> by telebirr to <strong className="mono" style={{ color: 'var(--ink)' }}>{data.payTo.phone}</strong> ({data.payTo.name}) <CopyButton text={data.payTo.phone} label="Copy number" /></li>
              <li>Paste the transaction ID from the telebirr SMS (or the whole SMS) below.</li>
            </ol>
            <Field label="Transaction ID" hint="10 characters, e.g. DL585K0KDU">
              <textarea className="textarea mono" style={{ minHeight: 64 }} value={input} onChange={(e) => setInput(e.target.value)} placeholder="DL585K0KDU" />
            </Field>
            <button className="btn primary large" disabled={busy || input.trim().length < 8} onClick={verify}>{busy ? 'Checking payment…' : `Confirm payment · ${chosen?.name} × ${months}`}</button>
            {result && result.state !== 'passed' && (
              <p className="small" style={{ color: result.state === 'checking' ? 'var(--warn)' : 'var(--error)' }}>{result.message}</p>
            )}
            {result?.state === 'passed' && <p className="small" style={{ color: 'var(--ok)' }}>Payment confirmed. Your plan is active until {when(result.expiresAt)}.</p>}
          </>
        )}
      </div>

      {(data.payments.length > 0 || data.pending.length > 0) && (
        <div className="card flush" style={{ marginTop: 14 }}>
          <div style={{ padding: '16px 18px' }}><h3>Payments</h3></div>
          {data.pending.map((p) => (
            <div className="list-row" key={p.reference}>
              <span className="mono grow">{p.reference}</span>
              <span className="small muted">{p.lastError ?? (p.status === 'waiting' ? 'Still checking…' : p.status === 'gave_up' ? 'Could not be checked. Contact us.' : 'Not accepted')}</span>
            </div>
          ))}
          {data.payments.map((p) => (
            <div className="list-row" key={p.reference}>
              <span className="mono grow">{p.reference}</span>
              <span className="small muted">{p.plan} × {p.months} · {nf.format(Number(p.amount))} ETB · {when(p.verifiedAt)}</span>
              <Pill tone="ok">Paid</Pill>
            </div>
          ))}
        </div>
      )}
    </>
  );
}
