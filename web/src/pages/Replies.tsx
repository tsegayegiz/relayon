import { get, when } from '../api';
import { Empty, PageHead, Skeleton, useLoad } from '../ui';

interface Inbound { id: string; fromPhone: string; body: string; receivedAt: string; contactName: string | null; optedOut: boolean }

export default function Replies() {
  const { data, refresh } = useLoad(() => get<Inbound[]>('/api/inbound'));
  return (
    <>
      <PageHead title="Replies" sub="Answers your customers sent back. STOP replies are honoured automatically.">
        <button className="btn" onClick={refresh}>Refresh</button>
      </PageHead>
      <div className="card flush">
        {!data ? (
          <div className="stack" style={{ padding: 18 }}><Skeleton /><Skeleton /></div>
        ) : data.length === 0 ? (
          <Empty title="No replies yet">When a customer answers one of your messages, it appears here.</Empty>
        ) : (
          data.map((r) => (
            <div className="list-row" key={r.id} style={{ alignItems: 'flex-start' }}>
              <div className="grow">
                <div className="row">
                  <strong>{r.contactName || r.fromPhone}</strong>
                  {r.contactName && <span className="mono small faint">{r.fromPhone}</span>}
                  {r.optedOut && <span className="pill">Opted out</span>}
                </div>
                <p style={{ marginTop: 4, whiteSpace: 'pre-wrap' }}>{r.body}</p>
              </div>
              <span className="small faint mono">{when(r.receivedAt)}</span>
            </div>
          ))
        )}
      </div>
    </>
  );
}
