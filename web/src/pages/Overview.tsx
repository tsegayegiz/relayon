import { Link } from 'react-router-dom';
import { type AccountInfo, type Device, type Message, ago, get, nf, when } from '../api';
import { Empty, Icon, PageHead, Pill, Skeleton, StatusPill, useLoad } from '../ui';

export default function Overview() {
  const { data: info } = useLoad(() => get<AccountInfo>('/api/account'));
  const { data: devices } = useLoad(() => get<Device[]>('/api/devices'));
  const { data: recent } = useLoad(() => get<{ messages: Message[] }>('/api/messages'));

  const quota = info?.account.monthlyQuota ?? 0;
  const used = info?.usage.usedThisMonth ?? 0;
  const pct = quota ? Math.min(100, Math.round((used / quota) * 100)) : 0;
  const online = devices?.filter((d) => d.online).length ?? 0;
  const deliveredRate =
    info && info.usage.delivered + info.usage.failed > 0 ? Math.round((info.usage.delivered / (info.usage.delivered + info.usage.failed)) * 100) : null;

  return (
    <>
      <PageHead title={info ? info.account.name : 'Overview'} sub="Your SMS gateway at a glance">
        <Link to="/send" className="btn primary">
          <Icon name="send" /> Send SMS
        </Link>
      </PageHead>

      {devices && devices.length === 0 && (
        <div className="card" style={{ marginBottom: 14, borderColor: 'var(--border-strong)' }}>
          <div className="row between wrap">
            <div className="row">
              <div className="icon-tile"><Icon name="phone" /></div>
              <div>
                <h3>Link your phone to start sending</h3>
                <p className="muted small">Messages go out from your own SIM. It takes one minute.</p>
              </div>
            </div>
            <Link to="/phones" className="btn primary">Link a phone</Link>
          </div>
        </div>
      )}

      <div className="grid grid-4">
        <div className="card stat">
          <div className="label">Sent today</div>
          <div className="value">{info ? nf.format(info.usage.today) : <Skeleton h={34} w={60} />}</div>
        </div>
        <div className="card stat">
          <div className="label">This month</div>
          <div className="value">
            {info ? nf.format(used) : <Skeleton h={34} w={60} />}
            <span className="faint" style={{ fontSize: 16 }}> / {nf.format(quota)}</span>
          </div>
          <div className={`meter ${pct > 85 ? 'warn' : ''}`}><div style={{ width: `${pct}%` }} /></div>
        </div>
        <div className="card stat">
          <div className="label">Delivered (30 days)</div>
          <div className="value">{deliveredRate === null ? '—' : `${deliveredRate}%`}</div>
        </div>
        <div className="card stat">
          <div className="label">Phones online</div>
          <div className="value">
            {devices ? online : <Skeleton h={34} w={40} />}
            <span className="faint" style={{ fontSize: 16 }}> / {devices?.length ?? 0}</span>
          </div>
        </div>
      </div>

      <div className="grid grid-2" style={{ marginTop: 14, gridTemplateColumns: 'minmax(0,2fr) minmax(0,1fr)' }}>
        <div className="card flush">
          <div className="row between" style={{ padding: '16px 18px' }}>
            <h3>Recent messages</h3>
            <Link to="/messages" className="btn ghost small">See all</Link>
          </div>
          {!recent ? (
            <div style={{ padding: 18 }} className="stack"><Skeleton /><Skeleton /><Skeleton /></div>
          ) : recent.messages.length === 0 ? (
            <Empty title="No messages yet" action={<Link to="/send" className="btn primary">Send your first SMS</Link>}>
              Messages you send from here, from automations or from your own system show up here.
            </Empty>
          ) : (
            recent.messages.slice(0, 6).map((m) => (
              <div className="list-row" key={m.id}>
                <div className="grow">
                  <div className="row">
                    <span className="mono">{m.contactName || m.to}</span>
                    <span className="faint small">{when(m.createdAt)}</span>
                  </div>
                  <div className="muted small clip">{m.text}</div>
                </div>
                <StatusPill status={m.status} />
              </div>
            ))
          )}
        </div>

        <div className="card flush">
          <div className="row between" style={{ padding: '16px 18px' }}>
            <h3>Phones</h3>
            <Link to="/phones" className="btn ghost small">Manage</Link>
          </div>
          {devices?.map((d) => (
            <div className="list-row" key={d.id}>
              <div className="icon-tile"><Icon name="phone" /></div>
              <div className="grow">
                <div>{d.name}</div>
                <div className="faint small">{d.online ? `${d.sentToday} sent today` : `Last seen ${ago(d.lastSeenAt)}`}</div>
              </div>
              {d.paused ? <Pill>Paused</Pill> : d.online ? <Pill tone="ok" pulse>Online</Pill> : <Pill tone="warn">Offline</Pill>}
            </div>
          ))}
          {devices?.length === 0 && <p className="muted small" style={{ padding: '0 18px 18px' }}>No phone linked yet.</p>}
          {info && info.account.plan === 'trial' && (
            <div style={{ padding: 18, borderTop: '1px solid var(--border)' }}>
              <div className="label">Free trial</div>
              <p className="small muted" style={{ margin: '6px 0 12px' }}>{nf.format(Math.max(0, quota - used))} free SMS left.</p>
              <Link to="/billing" className="btn small">See plans</Link>
            </div>
          )}
        </div>
      </div>
    </>
  );
}
