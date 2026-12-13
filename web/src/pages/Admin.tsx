import { useState } from 'react';
import { ago, get, nf, patch, when } from '../api';
import { Field, Modal, PageHead, Pill, Skeleton, useLoad, useToast } from '../ui';

interface Row {
  id: string; name: string; plan: string; status: string; monthlyQuota: number; planExpiresAt: string | null; createdAt: string;
  emails: string; devices: number; lastSeenAt: string | null; sentThisMonth: number; paidTotal: string;
}

/** The Relayon owner's page: every business, usage, and manual plan changes. */
export default function Admin() {
  const { data, refresh } = useLoad(() => get<Row[]>('/api/admin/accounts'));
  const [editing, setEditing] = useState<Row | null>(null);
  const paying = data?.filter((a) => a.plan !== 'trial' && a.status === 'active').length ?? 0;

  return (
    <>
      <PageHead title="Admin" sub={data ? `${data.length} businesses · ${paying} paying` : 'All businesses'} />
      <div className="card flush">
        {!data ? (
          <div className="stack" style={{ padding: 18 }}><Skeleton /><Skeleton /></div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead><tr><th>Business</th><th>Plan</th><th>This month</th><th>Phones</th><th>Paid</th><th /></tr></thead>
              <tbody>
                {data.map((a) => (
                  <tr key={a.id}>
                    <td>
                      <div className="row"><strong>{a.name}</strong>{a.status !== 'active' && <Pill tone="error">Suspended</Pill>}</div>
                      <div className="faint small">{a.emails} · joined {when(a.createdAt)}</div>
                    </td>
                    <td className="small">{a.plan}<div className="faint">{a.planExpiresAt ? `until ${when(a.planExpiresAt)}` : ''}</div></td>
                    <td className="mono small">{nf.format(a.sentThisMonth)} / {nf.format(a.monthlyQuota)}</td>
                    <td className="small">{a.devices}<div className="faint">{a.lastSeenAt ? ago(a.lastSeenAt) : ''}</div></td>
                    <td className="mono small">{nf.format(Number(a.paidTotal))} ETB</td>
                    <td><button className="btn small" onClick={() => setEditing(a)}>Manage</button></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
      {editing && <Manage a={editing} onClose={() => setEditing(null)} onSaved={() => (setEditing(null), refresh())} />}
    </>
  );
}

function Manage({ a, onClose, onSaved }: { a: Row; onClose: () => void; onSaved: () => void }) {
  const toast = useToast();
  const [plan, setPlan] = useState(a.plan);
  const [quota, setQuota] = useState(a.monthlyQuota);
  const [months, setMonths] = useState(0);

  async function save(body: Record<string, unknown>) {
    try {
      await patch(`/api/admin/accounts/${a.id}`, body);
      toast('Saved');
      onSaved();
    } catch (e) {
      toast((e as Error).message, true);
    }
  }

  return (
    <Modal title={a.name} onClose={onClose}>
      <div className="stack">
        <div className="grid grid-2">
          <Field label="Plan">
            <select className="select" value={plan} onChange={(e) => setPlan(e.target.value)}>
              <option value="trial">trial</option><option value="starter">starter</option><option value="business">business</option>
            </select>
          </Field>
          <Field label="SMS per month"><input className="input mono" type="number" value={quota} onChange={(e) => setQuota(+e.target.value)} /></Field>
        </div>
        <Field label="Add months" hint="Extends from today or from the current end date, whichever is later.">
          <div className="chips">{[0, 1, 3, 6, 12].map((m) => <button key={m} className={`chip ${months === m ? 'on' : ''}`} onClick={() => setMonths(m)}>{m === 0 ? 'None' : `+${m}`}</button>)}</div>
        </Field>
        <button className="btn primary" onClick={() => save({ plan, monthlyQuota: quota, ...(months ? { extendMonths: months } : {}) })}>Save</button>
        <div className="divider" />
        {a.status === 'active'
          ? <button className="btn danger" onClick={() => confirm(`Suspend ${a.name}? Their messages stop.`) && save({ status: 'suspended' })}>Suspend business</button>
          : <button className="btn" onClick={() => save({ status: 'active' })}>Reactivate business</button>}
      </div>
    </Modal>
  );
}
