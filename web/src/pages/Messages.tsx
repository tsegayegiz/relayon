import { useState } from 'react';
import { type Message, get, post, when } from '../api';
import { Empty, PageHead, Skeleton, StatusPill, useLoad, useToast } from '../ui';

const FILTERS = [
  ['', 'All'],
  ['queued', 'Queued'],
  ['assigned', 'On phone'],
  ['sent', 'Sent'],
  ['delivered', 'Delivered'],
  ['failed', 'Failed'],
  ['blocked', 'Opted out'],
] as const;

export default function Messages() {
  const toast = useToast();
  const [status, setStatus] = useState('');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(1);
  const { data, refresh } = useLoad(
    () => get<{ messages: Message[]; total: number }>(`/api/messages?page=${page}${status ? `&status=${status}` : ''}${search ? `&search=${encodeURIComponent(search)}` : ''}`),
    [status, search, page],
  );

  async function cancel(id: string) {
    try {
      await post(`/api/messages/${id}/cancel`);
      toast('Message cancelled');
      refresh();
    } catch (e) {
      toast((e as Error).message, true);
    }
  }

  const pages = data ? Math.max(1, Math.ceil(data.total / 50)) : 1;

  return (
    <>
      <PageHead title="Messages" sub="Every SMS sent from your dashboard, automations and API, newest first. Kept for 90 days.">
        <button className="btn" onClick={refresh}>Refresh</button>
      </PageHead>
      <div className="row wrap" style={{ marginBottom: 14 }}>
        <div className="chips grow">
          {FILTERS.map(([v, l]) => (
            <button key={v} className={`chip ${status === v ? 'on' : ''}`} onClick={() => (setStatus(v), setPage(1))}>{l}</button>
          ))}
        </div>
        <input className="input" style={{ maxWidth: 260 }} placeholder="Search number, name or text" value={search} onChange={(e) => (setSearch(e.target.value), setPage(1))} />
      </div>
      <div className="card flush">
        {!data ? (
          <div className="stack" style={{ padding: 18 }}><Skeleton /><Skeleton /><Skeleton /></div>
        ) : data.messages.length === 0 ? (
          <Empty title="Nothing here">No messages match this filter.</Empty>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr><th>To</th><th>Message</th><th>Source</th><th>Time</th><th>Status</th><th /></tr>
              </thead>
              <tbody>
                {data.messages.map((m) => (
                  <tr key={m.id}>
                    <td>
                      <div>{m.contactName || ''}</div>
                      <div className="mono small faint">{m.to}</div>
                    </td>
                    <td><div className="clip" title={m.text}>{m.text}</div>{m.error && <div className="small" style={{ color: 'var(--error)' }}>{m.error}</div>}</td>
                    <td className="small muted">{m.source}</td>
                    <td className="small muted mono">{when(m.sentAt ?? m.sendAt)}</td>
                    <td><StatusPill status={m.status} /></td>
                    <td>{(m.status === 'queued' || m.status === 'assigned') && <button className="btn ghost small" onClick={() => cancel(m.id)}>Cancel</button>}</td>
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
    </>
  );
}
