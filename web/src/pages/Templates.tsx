import { useState } from 'react';
import { type Template, del, get, post, put, segments } from '../api';
import { Empty, Field, Icon, Modal, PageHead, useLoad, useToast } from '../ui';

export default function Templates() {
  const { data, refresh } = useLoad(() => get<Template[]>('/api/templates'));
  const [editing, setEditing] = useState<Partial<Template> | null>(null);

  return (
    <>
      <PageHead title="Templates" sub="Reusable messages. {name} and your contact fields are filled in for each person.">
        <button className="btn primary" onClick={() => setEditing({ name: '', body: '' })}><Icon name="plus" /> New template</button>
      </PageHead>
      {data?.length === 0 ? (
        <div className="card">
          <Empty title="No templates yet" action={<button className="btn primary" onClick={() => setEditing({ name: 'Expiry reminder', body: 'Hi {name}, your package ends on {expiry_date}. Renew to keep watching. Reply STOP to opt out.' })}>Start from an example</button>}>
            Save the messages you send often, like appointment reminders or renewal notices.
          </Empty>
        </div>
      ) : (
        <div className="grid grid-3">
          {data?.map((t) => (
            <button key={t.id} className="card" style={{ textAlign: 'left', cursor: 'pointer', color: 'inherit', font: 'inherit' }} onClick={() => setEditing(t)}>
              <div className="row between"><h3>{t.name}</h3><span className="faint small mono">{segments(t.body).parts} SMS</span></div>
              <p className="muted small" style={{ marginTop: 8, whiteSpace: 'pre-wrap', display: '-webkit-box', WebkitLineClamp: 4, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>{t.body}</p>
            </button>
          ))}
        </div>
      )}
      {editing && <Editor t={editing} onClose={() => setEditing(null)} onSaved={() => (setEditing(null), refresh())} />}
    </>
  );
}

function Editor({ t, onClose, onSaved }: { t: Partial<Template>; onClose: () => void; onSaved: () => void }) {
  const toast = useToast();
  const [name, setName] = useState(t.name ?? '');
  const [body, setBody] = useState(t.body ?? '');
  const [error, setError] = useState<string | null>(null);
  const seg = segments(body);

  async function save() {
    try {
      if (t.id) await put(`/api/templates/${t.id}`, { name, body });
      else await post('/api/templates', { name, body });
      toast('Template saved');
      onSaved();
    } catch (e) {
      setError((e as Error).message);
    }
  }

  async function remove() {
    try {
      await del(`/api/templates/${t.id}`);
      onSaved();
    } catch (e) {
      setError((e as Error).message);
    }
  }

  return (
    <Modal title={t.id ? 'Edit template' : 'New template'} onClose={onClose}>
      <div className="stack">
        <Field label="Name"><input className="input" value={name} onChange={(e) => setName(e.target.value)} /></Field>
        <Field label="Message" hint={`${body.length} characters · ${seg.parts} SMS${seg.unicode ? ' (Amharic uses 70 characters per SMS)' : ''}`} error={error}>
          <textarea className="textarea" value={body} onChange={(e) => setBody(e.target.value)} />
        </Field>
        <div className="row between">
          {t.id ? <button className="btn danger small" onClick={remove}>Delete</button> : <span />}
          <button className="btn primary" disabled={!name.trim() || !body.trim()} onClick={save}>Save</button>
        </div>
      </div>
    </Modal>
  );
}
