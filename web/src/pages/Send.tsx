import { useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { type Contact, type Template, get, post, segments } from '../api';
import { Field, Icon, PageHead, useLoad, useToast } from '../ui';

/** Compose: pick contacts and/or type numbers, write text or use a template, send now or later. */
export default function Send() {
  const toast = useToast();
  const nav = useNavigate();
  const [search, setSearch] = useState('');
  const { data: contacts } = useLoad(() => get<{ contacts: Contact[]; total: number }>(`/api/contacts?search=${encodeURIComponent(search)}`), [search]);
  const { data: templates } = useLoad(() => get<Template[]>('/api/templates'));
  const { data: fields } = useLoad(() => get<string[]>('/api/contacts/fields'));

  const [picked, setPicked] = useState<Map<string, Contact>>(new Map());
  const [numbers, setNumbers] = useState('');
  const [text, setText] = useState('');
  const [later, setLater] = useState(false);
  const [sendAt, setSendAt] = useState('');
  const [busy, setBusy] = useState(false);

  const typed = numbers.split(/[\s,;]+/).map((n) => n.trim()).filter(Boolean);
  const recipients = picked.size + typed.length;
  const seg = segments(text);
  const preview = useMemo(() => {
    const first = [...picked.values()][0];
    if (!first) return text;
    return text.replace(/\{([a-zA-Z0-9_]+)\}/g, (w, k: string) =>
      k === 'name' ? first.name : k === 'phone' ? first.phone : first.fields[k] != null ? String(first.fields[k]) : w,
    );
  }, [text, picked]);

  function toggle(c: Contact) {
    const next = new Map(picked);
    next.has(c.id) ? next.delete(c.id) : next.set(c.id, c);
    setPicked(next);
  }

  async function send() {
    setBusy(true);
    try {
      const r = await post<{ queued: number }>('/api/messages', {
        contactIds: [...picked.keys()],
        numbers: typed,
        text,
        sendAt: later && sendAt ? new Date(sendAt).toISOString() : undefined,
      });
      toast(`${r.queued} message${r.queued === 1 ? '' : 's'} queued`);
      nav('/messages');
    } catch (e) {
      toast((e as Error).message, true);
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <PageHead title="Send SMS" sub="Messages go out from your linked phone's SIM, spaced safely." />
      <div className="grid grid-2">
        <div className="stack">
          <div className="card">
            <div className="card-head">
              <h3>Recipients</h3>
              <span className="pill">{recipients} selected</span>
            </div>
            <div className="row" style={{ marginBottom: 10 }}>
              <input className="input" placeholder="Search contacts" value={search} onChange={(e) => setSearch(e.target.value)} />
            </div>
            <div style={{ maxHeight: 260, overflow: 'auto', border: '1px solid var(--border)', borderRadius: 12 }}>
              {contacts?.contacts.length === 0 && <p className="muted small" style={{ padding: 14 }}>No contacts found. Add them in Contacts, or type numbers below.</p>}
              {contacts?.contacts.map((c) => (
                <label key={c.id} className="list-row" style={{ cursor: c.optedOutAt ? 'not-allowed' : 'pointer', opacity: c.optedOutAt ? 0.45 : 1, padding: '10px 14px' }}>
                  <input type="checkbox" disabled={!!c.optedOutAt} checked={picked.has(c.id)} onChange={() => toggle(c)} />
                  <div className="grow">
                    <div>{c.name || 'No name'}</div>
                    <div className="faint small mono">{c.phone}</div>
                  </div>
                  {c.optedOutAt && <span className="pill">Opted out</span>}
                </label>
              ))}
            </div>
            {contacts && contacts.contacts.length > 0 && (
              <div className="row" style={{ marginTop: 10 }}>
                <button className="btn small" onClick={() => setPicked(new Map(contacts.contacts.filter((c) => !c.optedOutAt).map((c) => [c.id, c])))}>
                  Select all shown
                </button>
                {picked.size > 0 && <button className="btn ghost small" onClick={() => setPicked(new Map())}>Clear</button>}
              </div>
            )}
            <div style={{ marginTop: 16 }}>
              <Field label="Or type numbers" hint="Separate with commas or new lines. 09…, 07… or +251…">
                <textarea className="textarea mono" style={{ minHeight: 70 }} value={numbers} onChange={(e) => setNumbers(e.target.value)} placeholder="0911223344, 0922334455" />
              </Field>
            </div>
          </div>
        </div>

        <div className="stack">
          <div className="card stack">
            <div className="card-head" style={{ marginBottom: 0 }}>
              <h3>Message</h3>
              {templates && templates.length > 0 && (
                <select className="select" style={{ width: 'auto' }} value="" onChange={(e) => setText(templates.find((t) => t.id === e.target.value)?.body ?? text)}>
                  <option value="">Use a template…</option>
                  {templates.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
                </select>
              )}
            </div>
            <textarea className="textarea" value={text} onChange={(e) => setText(e.target.value)} placeholder="Hi {name}, your appointment is tomorrow at 10:00. Reply STOP to opt out." />
            <div className="row between wrap">
              <div className="chips">
                {['name', ...(fields ?? [])].map((f) => (
                  <button key={f} className="chip" onClick={() => setText((t) => t + `{${f}}`)}>{`{${f}}`}</button>
                ))}
              </div>
              <span className={`small mono ${seg.parts > 1 ? '' : 'faint'}`} title={seg.unicode ? 'Amharic or emoji: 70 characters per SMS' : '160 characters per SMS'}>
                {text.length} chars · {seg.parts} SMS{seg.unicode ? ' · Unicode' : ''}
              </span>
            </div>
            {picked.size > 0 && text.includes('{') && (
              <div>
                <div className="label" style={{ marginBottom: 6 }}>Preview for {[...picked.values()][0]!.name || 'first contact'}</div>
                <div className="code" style={{ whiteSpace: 'pre-wrap' }}>{preview}</div>
              </div>
            )}
          </div>

          <div className="card stack">
            <div className="row between">
              <h3>When</h3>
              <div className="chips">
                <button className={`chip ${!later ? 'on' : ''}`} onClick={() => setLater(false)}>Now</button>
                <button className={`chip ${later ? 'on' : ''}`} onClick={() => setLater(true)}>Later</button>
              </div>
            </div>
            {later && <input className="input" type="datetime-local" value={sendAt} onChange={(e) => setSendAt(e.target.value)} />}
            <p className="hint">Nothing is sent during your quiet hours (Settings); those messages wait until morning.</p>
            <button className="btn primary large" disabled={busy || !recipients || !text.trim() || (later && !sendAt)} onClick={send}>
              <Icon name="send" />
              {busy ? 'Queuing…' : `Send to ${recipients || 0} recipient${recipients === 1 ? '' : 's'} · ${recipients * seg.parts} SMS`}
            </button>
          </div>
        </div>
      </div>
    </>
  );
}
