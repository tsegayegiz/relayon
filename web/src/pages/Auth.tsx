import { type FormEvent, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { type User, post } from '../api';
import { Field, Mark } from '../ui';

function AuthLayout({ title, sub, children }: { title: string; sub: string; children: React.ReactNode }) {
  return (
    <div className="auth">
      <div className="auth-card">
        <div style={{ textAlign: 'center', marginBottom: 26 }}>
          <Mark size={52} />
          <h1 style={{ marginTop: 18 }}>{title}</h1>
          <p className="muted" style={{ marginTop: 8 }}>{sub}</p>
        </div>
        <div className="card">{children}</div>
      </div>
    </div>
  );
}

export function Login({ onDone }: { onDone: (u: User) => void }) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const nav = useNavigate();

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const r = await post<{ user: User }>('/api/auth/login', { email, password });
      onDone(r.user);
      nav('/');
    } catch (err) {
      setError((err as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthLayout title="Welcome back" sub="Log in to your Relayon dashboard">
      <form className="stack" onSubmit={submit}>
        <Field label="Email">
          <input className="input" type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label="Password" error={error}>
          <input className="input" type="password" autoComplete="current-password" required value={password} onChange={(e) => setPassword(e.target.value)} />
        </Field>
        <button className="btn primary large" disabled={busy}>{busy ? 'Logging in…' : 'Log in'}</button>
        <p className="muted small" style={{ textAlign: 'center' }}>
          New here? <Link to="/signup">Create an account</Link>
        </p>
      </form>
    </AuthLayout>
  );
}

export function Signup({ onDone }: { onDone: (u: User) => void }) {
  const [businessName, setBusinessName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const nav = useNavigate();

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const r = await post<{ user: User }>('/api/auth/signup', { businessName, email, password });
      onDone(r.user);
      nav('/phones');
    } catch (err) {
      setError((err as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthLayout title="Start with Relayon" sub="Send reminders from your own SIM. 100 SMS free to try.">
      <form className="stack" onSubmit={submit}>
        <Field label="Business name">
          <input className="input" required minLength={2} placeholder="e.g. Selam Beauty Salon" value={businessName} onChange={(e) => setBusinessName(e.target.value)} />
        </Field>
        <Field label="Email">
          <input className="input" type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label="Password" hint="At least 8 characters" error={error}>
          <input className="input" type="password" autoComplete="new-password" required minLength={8} value={password} onChange={(e) => setPassword(e.target.value)} />
        </Field>
        <button className="btn primary large" disabled={busy}>{busy ? 'Creating…' : 'Create account'}</button>
        <p className="muted small" style={{ textAlign: 'center' }}>
          Already have an account? <Link to="/">Log in</Link>
        </p>
      </form>
    </AuthLayout>
  );
}
