import QRCode from 'qrcode';
import { useEffect, useState } from 'react';
import { type Device, ago, del, get, patch, post } from '../api';
import { Empty, Field, Icon, Modal, PageHead, Pill, useLoad, useToast } from '../ui';

export default function Phones() {
  const toast = useToast();
  const { data, refresh } = useLoad(() => get<Device[]>('/api/devices'));
  const [linking, setLinking] = useState(false);
  const [editing, setEditing] = useState<Device | null>(null);

  // Online status changes on its own; refresh every 15 seconds while this page is open.
  useEffect(() => {
    const t = setInterval(refresh, 15_000);
    return () => clearInterval(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function togglePause(d: Device) {
    await patch(`/api/devices/${d.id}`, { paused: !d.paused });
    toast(d.paused ? 'Sending resumed' : 'Phone paused');
    refresh();
  }

  return (
    <>
      <PageHead title="Phones" sub="Your Android phones that send the SMS from their own SIM.">
        <button className="btn primary" onClick={() => setLinking(true)}><Icon name="plus" /> Link a phone</button>
      </PageHead>
      <div className="card flush">
        {data?.length === 0 ? (
          <Empty title="No phone linked yet" action={<button className="btn primary" onClick={() => setLinking(true)}>Link a phone</button>}>
            Install Relayon on an Android phone with a SIM, switch on “SMS gateway”, and scan a code from here.
          </Empty>
        ) : (
          data?.map((d) => (
            <div className="list-row" key={d.id}>
              <div className="icon-tile"><Icon name="phone" /></div>
              <div className="grow">
                <div className="row wrap">
                  <strong>{d.name}</strong>
                  {d.paused ? <Pill>Paused</Pill> : d.online ? <Pill tone="ok" pulse>Online</Pill> : <Pill tone="warn">Offline</Pill>}
                </div>
                <div className="faint small">
                  {[d.model, d.appVersion && `app ${d.appVersion}`, d.battery !== null && `battery ${d.battery}%`, `last seen ${ago(d.lastSeenAt)}`].filter(Boolean).join(' · ')}
                </div>
                <div className="muted small">{d.sentToday} sent today · limit {d.dailyCap}/day</div>
              </div>
              <button className="btn small" onClick={() => togglePause(d)}><Icon name={d.paused ? 'play' : 'pause'} />{d.paused ? 'Resume' : 'Pause'}</button>
              <button className="btn ghost small" onClick={() => setEditing(d)}>Edit</button>
            </div>
          ))
        )}
      </div>

      <div className="grid grid-3" style={{ marginTop: 14 }}>
        {[
          ['Safe spacing', 'Messages leave the phone a few seconds apart, like a person typing, so the SIM isn’t flagged.'],
          ['Daily limit', 'Each phone sends at most its daily limit (300 by default). The rest waits for tomorrow.'],
          ['Quiet hours', 'Nothing is sent at night. Messages due then go out in the morning.'],
        ].map(([t, d]) => (
          <div className="card" key={t}><h3>{t}</h3><p className="muted small" style={{ marginTop: 6 }}>{d}</p></div>
        ))}
      </div>

      {linking && <LinkPhone onClose={() => (setLinking(false), refresh())} />}
      {editing && <EditPhone d={editing} onClose={() => setEditing(null)} onSaved={() => (setEditing(null), refresh())} />}
    </>
  );
}

function LinkPhone({ onClose }: { onClose: () => void }) {
  const [state, setState] = useState<{ code: string; qr: string; expiresAt: string } | null>(null);
  const [img, setImg] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [left, setLeft] = useState(0);

  useEffect(() => {
    post<{ code: string; qr: string; expiresAt: string }>('/api/devices/pairing')
      .then(async (r) => {
        setState(r);
        setImg(await QRCode.toDataURL(r.qr, { margin: 0, width: 408, color: { dark: '#000000', light: '#ffffff' } }));
      })
      .catch((e: Error) => setError(e.message));
  }, []);

  useEffect(() => {
    if (!state) return;
    const tick = () => setLeft(Math.max(0, Math.round((new Date(state.expiresAt).getTime() - Date.now()) / 1000)));
    tick();
    const t = setInterval(tick, 1000);
    return () => clearInterval(t);
  }, [state]);

  return (
    <Modal title="Link a phone" onClose={onClose}>
      {error ? (
        <p className="error-text">{error}</p>
      ) : !state ? (
        <p className="muted">Making a code…</p>
      ) : (
        <div className="stack" style={{ textAlign: 'center' }}>
          <div className="qr">{img && <img src={img} alt="Pairing QR code" />}</div>
          <div className="pair-code">{state.code}</div>
          <p className="muted small">
            On the phone: open <strong>Relayon → Settings → SMS gateway</strong>, tap <strong>Link to dashboard</strong> and scan this code, or type it.
          </p>
          <p className={`small mono ${left < 60 ? '' : 'faint'}`} style={{ color: left < 60 ? 'var(--warn)' : undefined }}>
            {left > 0 ? `Valid for ${Math.floor(left / 60)}:${String(left % 60).padStart(2, '0')}` : 'Expired. Close and try again.'}
          </p>
          <button className="btn primary" onClick={onClose}>Done</button>
        </div>
      )}
    </Modal>
  );
}

function EditPhone({ d, onClose, onSaved }: { d: Device; onClose: () => void; onSaved: () => void }) {
  const toast = useToast();
  const [name, setName] = useState(d.name);
  const [cap, setCap] = useState(d.dailyCap);

  return (
    <Modal title="Edit phone" onClose={onClose}>
      <div className="stack">
        <Field label="Name"><input className="input" value={name} onChange={(e) => setName(e.target.value)} /></Field>
        <Field label="Daily limit" hint="Most SMS this phone sends per day. Keep it modest to protect the SIM.">
          <input className="input mono" type="number" min={1} max={2000} value={cap} onChange={(e) => setCap(+e.target.value)} />
        </Field>
        <div className="row between">
          <button
            className="btn danger small"
            onClick={async () => {
              if (!confirm(`Unlink ${d.name}? It will stop sending immediately.`)) return;
              await del(`/api/devices/${d.id}`);
              toast('Phone unlinked');
              onSaved();
            }}
          >
            Unlink phone
          </button>
          <button className="btn primary" onClick={async () => (await patch(`/api/devices/${d.id}`, { name, dailyCap: cap }), toast('Saved'), onSaved())}>Save</button>
        </div>
      </div>
    </Modal>
  );
}
