import { useState } from 'react';
import { get, nf, post, when } from '../api';
import { Empty, Field, Icon, Modal, PageHead, Pill, Skeleton, Switch, useLoad, useToast } from '../ui';

interface Received {
  id: string; bank: string; amount: number; payerName: string | null; payerPhone: string | null; reference: string | null;
  receivedAt: string; test: boolean; requestId: string | null; orderId: string | null;
}
interface Request {
  id: string; status: string; amount: number | null; baseAmount: number | null; reference: string | null; payerPhone: string | null;
  payerName: string | null; orderId: string | null; expiresAt: string; paidAt: string | null; createdAt: string;
}

const tone = (s: string) => (s === 'paid' ? 'ok' : s === 'pending' ? 'warn' : '') as '' | 'ok' | 'warn';

/** Payments seen by the linked phones, and orders waiting for payment. */
export default function Payments() {
  const toast = useToast();
  const [tab, setTab] = useState<'received' | 'requests'>('received');
  const [filter, setFilter] = useState<'all' | 'unmatched' | 'matched'>('all');
  const { data: received, refresh: refreshReceived } = useLoad(() => get<{ payments: Received[]; total: number }>(`/api/payments?filter=${filter}`), [filter]);
  const { data: requests, refresh: refreshRequests } = useLoad(() => get<Request[]>('/api/payment-requests'));
  const [checking, setChecking] = useState(false);
  const [creating, setCreating] = useState(false);
  const [matching, setMatching] = useState<Request | null>(null);
  const refresh = () => (refreshReceived(), refreshRequests());

  return (
    <>
      <PageHead title="Payments" sub="Bank and telebirr payments your phone received, confirmed against your orders automatically.">
        <button className="btn" onClick={() => setChecking(true)}><Icon name="search" /> Check a transaction</button>
        <button className="btn primary" onClick={() => setCreating(true)}><Icon name="plus" /> Expect a payment</button>
      </PageHead>

      <div className="row wrap" style={{ marginBottom: 14 }}>
        <div className="chips grow">
          <button className={`chip ${tab === 'received' ? 'on' : ''}`} onClick={() => setTab('received')}>Received</button>
          <button className={`chip ${tab === 'requests' ? 'on' : ''}`} onClick={() => setTab('requests')}>
            Waiting for payment{requests ? ` · ${requests.filter((r) => r.status === 'pending').length}` : ''}
          </button>
        </div>
        {tab === 'received' && (
          <div className="chips">
            {(['all', 'unmatched', 'matched'] as const).map((f) => (
              <button key={f} className={`chip ${filter === f ? 'on' : ''}`} onClick={() => setFilter(f)}>{f === 'all' ? 'All' : f === 'unmatched' ? 'Not matched' : 'Matched'}</button>
            ))}
          </div>
        )}
        <button className="btn small" onClick={refresh}>Refresh</button>
      </div>

      {tab === 'received' ? (
        <div className="card flush">
          {!received ? (
            <div className="stack" style={{ padding: 18 }}><Skeleton /><Skeleton /></div>
          ) : received.payments.length === 0 ? (
            <Empty title="No payments yet">
              On the shop phone open Relayon → Settings → SMS gateway and switch on “Payment confirmation”. Every bank payment SMS then appears here within seconds.
            </Empty>
          ) : (
            <div className="table-wrap">
              <table>
                <thead><tr><th>Amount</th><th>From</th><th>Reference</th><th>Received</th><th>Order</th></tr></thead>
                <tbody>
                  {received.payments.map((p) => (
                    <tr key={p.id}>
                      <td><span className="mono">{nf.format(p.amount)} ETB</span><div className="faint small">{p.bank}{p.test ? ' · test' : ''}</div></td>
                      <td>{p.payerName || <span className="faint">—</span>}<div className="mono small faint">{p.payerPhone ?? ''}</div></td>
                      <td className="mono small">{p.reference ?? <span className="faint">none in SMS</span>}</td>
                      <td className="mono small muted">{when(p.receivedAt)}</td>
                      <td>{p.requestId ? <Pill tone="ok">{p.orderId ?? 'Matched'}</Pill> : <Pill>Not matched</Pill>}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      ) : (
        <div className="card flush">
          {!requests ? (
            <div className="stack" style={{ padding: 18 }}><Skeleton /><Skeleton /></div>
          ) : requests.length === 0 ? (
            <Empty title="Nothing waiting">Orders from your website appear here while they wait for payment. You can also add one with “Expect a payment”.</Empty>
          ) : (
            <div className="table-wrap">
              <table>
                <thead><tr><th>Order</th><th>Amount</th><th>Match by</th><th>Created</th><th>Status</th><th /></tr></thead>
                <tbody>
                  {requests.map((r) => (
                    <tr key={r.id}>
                      <td className="mono small">{r.orderId ?? r.id.slice(0, 8)}</td>
                      <td className="mono">{r.amount !== null ? `${nf.format(r.amount)} ETB` : '—'}{r.baseAmount && r.amount !== r.baseAmount ? <div className="faint small">order {nf.format(r.baseAmount)}</div> : null}</td>
                      <td className="small muted">{r.reference ? <span className="mono">{r.reference}</span> : [r.payerPhone && `phone …${r.payerPhone.slice(-4)}`, r.payerName].filter(Boolean).join(' · ') || 'amount'}</td>
                      <td className="mono small muted">{when(r.createdAt)}</td>
                      <td><Pill tone={tone(r.status)} pulse={r.status === 'pending'}>{r.status === 'pending' ? 'Waiting' : r.status}</Pill></td>
                      <td>{(r.status === 'pending' || r.status === 'expired') && <button className="btn ghost small" onClick={() => setMatching(r)}>Match by hand</button>}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {checking && <CheckReference onClose={() => (setChecking(false), refresh())} />}
      {creating && <Expect onClose={() => (setCreating(false), refresh())} />}
      {matching && (
        <MatchByHand r={matching} onClose={() => setMatching(null)} onDone={() => (setMatching(null), toast('Payment matched'), refresh())} />
      )}
    </>
  );
}

function CheckReference({ onClose }: { onClose: () => void }) {
  const [reference, setReference] = useState('');
  const [amount, setAmount] = useState('');
  const [result, setResult] = useState<{ status: string; received?: number } | null>(null);
  const [busy, setBusy] = useState(false);
  const labels: Record<string, [string, string]> = {
    paid: ['Paid ✓', 'var(--ok)'],
    pending: ['Not received yet. It will be confirmed automatically when the bank SMS arrives.', 'var(--warn)'],
    used: ['Already used for another order.', 'var(--error)'],
    amount_too_low: ['Received, but the amount is too low.', 'var(--error)'],
  };
  return (
    <Modal title="Check a transaction" onClose={onClose}>
      <div className="stack">
        <p className="muted small">Type the transaction number the customer shows you (telebirr, CBE, Awash…).</p>
        <Field label="Transaction number"><input className="input mono" autoFocus value={reference} onChange={(e) => setReference(e.target.value.toUpperCase())} placeholder="DJJ928K0V3" /></Field>
        <Field label="Amount (optional)" hint="If set, the payment must be at least this much."><input className="input mono" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} /></Field>
        <button className="btn primary" disabled={busy || reference.length < 6} onClick={async () => {
          setBusy(true);
          try {
            setResult(await post('/api/payments/verify', { reference, amount: amount ? Number(amount) : undefined }));
          } finally {
            setBusy(false);
          }
        }}>{busy ? 'Checking…' : 'Check'}</button>
        {result && (
          <p className="small" style={{ color: labels[result.status]?.[1] }}>
            {labels[result.status]?.[0] ?? result.status}{result.received ? ` (${nf.format(result.received)} ETB received)` : ''}
          </p>
        )}
      </div>
    </Modal>
  );
}

function Expect({ onClose }: { onClose: () => void }) {
  const toast = useToast();
  const [amount, setAmount] = useState('');
  const [phone, setPhone] = useState('');
  const [name, setName] = useState('');
  const [orderId, setOrderId] = useState('');
  const [unique, setUnique] = useState(false);
  const [made, setMade] = useState<{ amount: number } | null>(null);
  return (
    <Modal title="Expect a payment" onClose={onClose}>
      {made ? (
        <div className="stack">
          <p>Ask the customer to pay exactly</p>
          <div className="pair-code">{nf.format(made.amount)} ETB</div>
          <p className="muted small">It will be confirmed here automatically when the bank SMS reaches your phone (within 30 minutes).</p>
          <button className="btn primary" onClick={onClose}>Done</button>
        </div>
      ) : (
        <div className="stack">
          <Field label="Amount (ETB)"><input className="input mono" inputMode="decimal" autoFocus value={amount} onChange={(e) => setAmount(e.target.value)} /></Field>
          <Field label="Customer's phone (telebirr)" hint="Matches the last 4 digits telebirr shows."><input className="input mono" value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="0911223344" /></Field>
          <Field label="Customer's name (bank transfer)" hint="CBE and Awash show the payer's name."><input className="input" value={name} onChange={(e) => setName(e.target.value)} /></Field>
          <Field label="Order number (optional)"><input className="input mono" value={orderId} onChange={(e) => setOrderId(e.target.value)} /></Field>
          <div className="row between">
            <div>
              <div>Unique amount</div>
              <div className="hint">For banks that show no payer details: the customer pays e.g. 501 instead of 500.</div>
            </div>
            <Switch on={unique} onChange={setUnique} label="Unique amount" />
          </div>
          <button className="btn primary" disabled={!Number(amount)} onClick={async () => {
            try {
              setMade(await post('/api/payment-requests', { amount: Number(amount), payerPhone: phone || undefined, payerName: name || undefined, orderId: orderId || undefined, uniqueAmount: unique }));
            } catch (e) {
              toast((e as Error).message, true);
            }
          }}>Create</button>
        </div>
      )}
    </Modal>
  );
}

function MatchByHand({ r, onClose, onDone }: { r: Request; onClose: () => void; onDone: () => void }) {
  const toast = useToast();
  const { data } = useLoad(() => get<{ payments: Received[] }>('/api/payments?filter=unmatched'));
  return (
    <Modal title={`Match ${r.orderId ?? 'payment request'}`} onClose={onClose}>
      <p className="muted small" style={{ marginBottom: 12 }}>Pick the payment that belongs to this order ({r.amount !== null ? `${nf.format(r.amount)} ETB` : 'any amount'}).</p>
      {data?.payments.length === 0 && <p className="muted">No unmatched payments.</p>}
      <div className="stack" style={{ gap: 8 }}>
        {data?.payments.map((p) => (
          <button key={p.id} className="card row between" style={{ cursor: 'pointer', color: 'inherit', font: 'inherit', padding: 14 }} onClick={async () => {
            try {
              await post(`/api/payment-requests/${r.id}/match`, { paymentId: p.id });
              onDone();
            } catch (e) {
              toast((e as Error).message, true);
            }
          }}>
            <div style={{ textAlign: 'left' }}>
              <div className="mono">{nf.format(p.amount)} ETB · {p.bank}</div>
              <div className="faint small">{p.payerName ?? p.payerPhone ?? 'no payer details'} · {when(p.receivedAt)}</div>
            </div>
            <Icon name="check" />
          </button>
        ))}
      </div>
    </Modal>
  );
}
