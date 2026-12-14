import { useState } from 'react';
import { type AccountInfo, ago, del, get, patch, post } from '../api';
import { CopyButton, Field, Icon, Modal, PageHead, useLoad, useToast } from '../ui';

interface Key { id: string; name: string; prefix: string; lastUsedAt: string | null; revokedAt: string | null; createdAt: string }

export default function Developers() {
  const toast = useToast();
  const { data: keys, refresh } = useLoad(() => get<Key[]>('/api/keys'));
  const { data: info, refresh: refreshInfo } = useLoad(() => get<AccountInfo>('/api/account'));
  const [creating, setCreating] = useState(false);
  const [newKey, setNewKey] = useState<string | null>(null);
  const [webhook, setWebhook] = useState<string | null>(null);
  const origin = window.location.origin;

  async function saveWebhook() {
    try {
      await patch('/api/account', { webhookUrl: webhook || null });
      toast('Webhook saved');
      setWebhook(null);
      refreshInfo();
    } catch (e) {
      toast((e as Error).message, true);
    }
  }

  return (
    <>
      <PageHead title="Developers" sub="Send SMS from your own system: booking apps, subscription systems, websites." />

      <div className="card flush" style={{ marginBottom: 14 }}>
        <div className="row between" style={{ padding: '16px 18px' }}>
          <h3>API keys</h3>
          <button className="btn primary small" onClick={() => setCreating(true)}><Icon name="plus" /> New key</button>
        </div>
        {keys?.length === 0 && <p className="muted small" style={{ padding: '0 18px 18px' }}>No keys yet.</p>}
        {keys?.map((k) => (
          <div className="list-row" key={k.id}>
            <div className="icon-tile"><Icon name="key" /></div>
            <div className="grow">
              <div><strong>{k.name}</strong> <span className="mono small faint">{k.prefix}…</span></div>
              <div className="faint small">{k.revokedAt ? 'Revoked' : `Last used ${ago(k.lastUsedAt)}`}</div>
            </div>
            {!k.revokedAt && (
              <button className="btn danger small" onClick={async () => { if (confirm('Revoke this key? Systems using it will stop working.')) { await del(`/api/keys/${k.id}`); refresh(); } }}>
                Revoke
              </button>
            )}
          </div>
        ))}
      </div>

      <div className="grid grid-2">
        <div className="card stack">
          <h3>Send an SMS</h3>
          <div className="code">{`curl ${origin}/v1/messages \\
  -H "Authorization: Bearer `}<b>rly_your_key</b>{`" \\
  -H "Content-Type: application/json" \\
  -d '{
    "to": "0911223344",
    "text": "Your appointment is tomorrow at 10:00",
    "sendAt": "2026-12-20T07:00:00Z",
    "idempotencyKey": "booking-1042"
  }'`}</div>
          <p className="muted small">
            <span className="mono">to</span> can be one number or a list of up to 100. <span className="mono">sendAt</span> is optional.
            The same <span className="mono">idempotencyKey</span> never sends twice, so retries are safe.
          </p>
          <div className="code">{`GET    /v1/messages/:id     status of one message
GET    /v1/messages         latest messages (?status=failed)
DELETE /v1/messages/:id     cancel before it is sent
GET    /v1/account          plan and usage this month`}</div>
          <p className="muted small">Statuses: queued → assigned (on the phone) → sent → delivered, or failed / cancelled / blocked (opted out).</p>
        </div>

        <div className="card stack">
          <h3>Webhooks</h3>
          <p className="muted small">We POST status changes (<span className="mono">message.status</span>) and customer replies (<span className="mono">message.received</span>) to your address.</p>
          <Field label="Webhook address" hint="Must start with https://">
            <div className="row">
              <input className="input mono" placeholder="https://your-system.et/relayon" value={webhook ?? info?.account.webhookUrl ?? ''} onChange={(e) => setWebhook(e.target.value)} />
              <button className="btn" disabled={webhook === null} onClick={saveWebhook}>Save</button>
            </div>
          </Field>
          {info?.account.webhookSecret && (
            <Field label="Signing secret" hint={<>Check the <span className="mono">X-Relayon-Signature</span> header: <span className="mono">sha256=HMAC(secret, raw body)</span>.</>}>
              <div className="secret">
                <span className="grow">{info.account.webhookSecret}</span>
                <CopyButton text={info.account.webhookSecret} />
              </div>
            </Field>
          )}
          <div className="code">{`{
  "event": "message.status",
  "data": { "id": "…", "to": "+251911223344",
            "status": "delivered", … },
  "sentAt": "2026-12-20T07:00:04Z"
}`}</div>
        </div>
      </div>

      <div className="card stack" style={{ marginTop: 14 }}>
        <h3>Confirm payments</h3>
        <p className="muted small">
          Your shop phone reads every bank and telebirr payment SMS. Use it to confirm orders on your website, in two ways.
        </p>
        <div className="grid grid-2">
          <div className="stack">
            <div className="label">1 · Customer types the transaction number</div>
            <div className="code">{`POST /v1/payments/verify
{ "reference": "DJJ928K0V3",
  "amount": 500, "orderId": "A-1042" }

→ "paid" | "pending" | "used" | "amount_too_low"`}</div>
            <p className="hint">“pending” means the SMS hasn't arrived yet. It is confirmed automatically, and you get a payment.confirmed webhook.</p>
          </div>
          <div className="stack">
            <div className="label">2 · Fully automatic</div>
            <div className="code">{`POST /v1/payment-requests
{ "amount": 500, "orderId": "A-1042",
  "payerPhone": "0911223344",   // telebirr
  "payerName": "Abebe Kebede",  // bank transfer
  "uniqueAmount": true }        // e.g. pay 501

GET /v1/payment-requests/:id  → status "paid"`}</div>
            <p className="hint">Matched by amount plus the payer's phone or name, or by a unique amount when the bank shows no payer.</p>
          </div>
        </div>
        <p className="muted small">Webhooks: <span className="mono">payment.received</span>, <span className="mono">payment.confirmed</span>, <span className="mono">payment.expired</span>. A payment can never confirm two orders.</p>
      </div>

      {creating && <CreateKey onClose={() => setCreating(false)} onCreated={(k) => (setCreating(false), setNewKey(k), refresh())} />}
      {newKey && (
        <Modal title="Your new API key" onClose={() => setNewKey(null)}>
          <div className="stack">
            <p className="muted small">Copy it now and keep it secret. <strong style={{ color: 'var(--ink)' }}>It won’t be shown again.</strong></p>
            <div className="secret"><span className="grow">{newKey}</span><CopyButton text={newKey} /></div>
            <button className="btn primary" onClick={() => setNewKey(null)}>I’ve saved it</button>
          </div>
        </Modal>
      )}
    </>
  );
}

function CreateKey({ onClose, onCreated }: { onClose: () => void; onCreated: (key: string) => void }) {
  const [name, setName] = useState('');
  return (
    <Modal title="New API key" onClose={onClose}>
      <div className="stack">
        <Field label="Name" hint="Where you'll use it, e.g. Booking system"><input className="input" autoFocus value={name} onChange={(e) => setName(e.target.value)} /></Field>
        <button className="btn primary" disabled={!name.trim()} onClick={async () => onCreated((await post<{ key: string }>('/api/keys', { name })).key)}>Create key</button>
      </div>
    </Modal>
  );
}
