import { useState } from 'react';
import { type Template, del, get, post, put } from '../api';
import { Empty, Field, Icon, Modal, PageHead, Pill, Switch, useLoad, useToast } from '../ui';

interface Automation {
  id: string; name: string; templateId: string; templateName: string; dateField: string; offsetDays: number;
  sendHour: number; enabled: boolean; lastRunOn: string | null; sentTotal: number;
}

const describe = (a: { offsetDays: number; dateField: string; sendHour: number }) => {
  const d = Math.abs(a.offsetDays);
  const rel = a.offsetDays === 0 ? 'on' : `${d} day${d === 1 ? '' : 's'} ${a.offsetDays < 0 ? 'before' : 'after'}`;
  return `${rel} {${a.dateField}} at ${String(a.sendHour).padStart(2, '0')}:00`;
};

export default function Automations() {
  const toast = useToast();
  const { data, refresh } = useLoad(() => get<Automation[]>('/api/automations'));
  const { data: templates } = useLoad(() => get<Template[]>('/api/templates'));
  const [editing, setEditing] = useState<Partial<Automation> | null>(null);

  async function toggle(a: Automation, enabled: boolean) {
    await put(`/api/automations/${a.id}`, { name: a.name, templateId: a.templateId, dateField: a.dateField, offsetDays: a.offsetDays, sendHour: a.sendHour, enabled });
    toast(enabled ? 'Automation on' : 'Automation paused');
    refresh();
  }

  return (
    <>
      <PageHead title="Automations" sub="Reminders that send themselves, based on a date in each contact (e.g. expiry_date).">
        <button className="btn primary" disabled={!templates?.length} onClick={() => setEditing({ offsetDays: -3, sendHour: 9, dateField: 'expiry_date', enabled: true })}>
          <Icon name="plus" /> New automation
        </button>
      </PageHead>
      {templates?.length === 0 && <p className="muted" style={{ marginBottom: 14 }}>Create a template first, then use it here.</p>}
      <div className="card flush">
        {data?.length === 0 ? (
          <Empty title="No automations yet">
            Example: “3 days before {'{expiry_date}'}, send the renewal template at 9:00”. Each person gets it once.
          </Empty>
        ) : (
          data?.map((a) => (
            <div className="list-row" key={a.id}>
              <div className="icon-tile"><Icon name="clock" /></div>
              <button className="grow" style={{ all: 'unset', cursor: 'pointer', flex: 1 }} onClick={() => setEditing(a)}>
                <div className="row"><strong>{a.name}</strong>{!a.enabled && <Pill>Paused</Pill>}</div>
                <div className="muted small">{a.templateName} · {describe(a)}</div>
                <div className="faint small">{a.sentTotal} sent{a.lastRunOn ? ` · last ran ${a.lastRunOn}` : ''}</div>
              </button>
              <Switch on={a.enabled} onChange={(v) => toggle(a, v)} label="Enabled" />
            </div>
          ))
        )}
      </div>
      {editing && templates && <Editor a={editing} templates={templates} onClose={() => setEditing(null)} onSaved={() => (setEditing(null), refresh())} />}
    </>
  );
}

function Editor({ a, templates, onClose, onSaved }: { a: Partial<Automation>; templates: Template[]; onClose: () => void; onSaved: () => void }) {
  const toast = useToast();
  const { data: fields } = useLoad(() => get<string[]>('/api/contacts/fields'));
  const [name, setName] = useState(a.name ?? 'Renewal reminder');
  const [templateId, setTemplateId] = useState(a.templateId ?? templates[0]?.id ?? '');
  const [dateField, setDateField] = useState(a.dateField ?? 'expiry_date');
  const [days, setDays] = useState(Math.abs(a.offsetDays ?? 3));
  const [direction, setDirection] = useState<'before' | 'on' | 'after'>((a.offsetDays ?? -3) < 0 ? 'before' : (a.offsetDays ?? 0) === 0 ? 'on' : 'after');
  const [sendHour, setSendHour] = useState(a.sendHour ?? 9);
  const [preview, setPreview] = useState<{ count: number; upcoming: { name: string; phone: string; sendOn: string }[]; unreadable: number } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const offsetDays = direction === 'on' ? 0 : direction === 'before' ? -days : days;

  async function check() {
    setPreview(await post('/api/automations/preview', { dateField, offsetDays }));
  }

  async function save() {
    const body = { name, templateId, dateField, offsetDays, sendHour, enabled: a.enabled ?? true };
    try {
      if (a.id) await put(`/api/automations/${a.id}`, body);
      else await post('/api/automations', body);
      toast('Automation saved');
      onSaved();
    } catch (e) {
      setError((e as Error).message);
    }
  }

  return (
    <Modal title={a.id ? 'Edit automation' : 'New automation'} onClose={onClose}>
      <div className="stack">
        <Field label="Name"><input className="input" value={name} onChange={(e) => setName(e.target.value)} /></Field>
        <Field label="Template">
          <select className="select" value={templateId} onChange={(e) => setTemplateId(e.target.value)}>
            {templates.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
          </select>
        </Field>
        <Field label="Send" hint="Dates in contacts can be 2026-12-31 or 31/12/2026.">
          <div className="row wrap">
            {direction !== 'on' && <input className="input mono" type="number" min={1} max={365} style={{ width: 80 }} value={days} onChange={(e) => setDays(+e.target.value)} />}
            <select className="select" style={{ width: 'auto' }} value={direction} onChange={(e) => setDirection(e.target.value as typeof direction)}>
              <option value="before">days before</option>
              <option value="on">on the day of</option>
              <option value="after">days after</option>
            </select>
            <input className="input mono" list="fields" style={{ width: 160 }} value={dateField} onChange={(e) => setDateField(e.target.value.replace(/\W/g, '_'))} />
            <datalist id="fields">{fields?.map((f) => <option key={f} value={f} />)}</datalist>
            <span className="muted">at</span>
            <select className="select" style={{ width: 'auto' }} value={sendHour} onChange={(e) => setSendHour(+e.target.value)}>
              {Array.from({ length: 15 }, (_, i) => i + 6).map((h) => <option key={h} value={h}>{String(h).padStart(2, '0')}:00</option>)}
            </select>
          </div>
        </Field>
        <button className="btn small" style={{ alignSelf: 'flex-start' }} onClick={check}>Who gets it in the next 30 days?</button>
        {preview && (
          <div className="code" style={{ whiteSpace: 'pre-wrap' }}>
            {preview.count === 0 ? 'Nobody in the next 30 days.' : preview.upcoming.slice(0, 8).map((u) => `${u.sendOn}  ${u.name || u.phone}`).join('\n')}
            {preview.count > 8 ? `\n…and ${preview.count - 8} more` : ''}
            {preview.unreadable > 0 ? `\n${preview.unreadable} contacts have a date we can't read.` : ''}
          </div>
        )}
        {error && <p className="error-text">{error}</p>}
        <div className="row between">
          {a.id ? <button className="btn danger small" onClick={async () => (await del(`/api/automations/${a.id}`), onSaved())}>Delete</button> : <span />}
          <button className="btn primary" disabled={!templateId || !dateField} onClick={save}>Save automation</button>
        </div>
      </div>
    </Modal>
  );
}
