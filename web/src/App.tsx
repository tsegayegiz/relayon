import { createContext, useContext, useEffect, useState } from 'react';
import { NavLink, Navigate, Route, Routes, useNavigate } from 'react-router-dom';
import { type User, get, post } from './api';
import Admin from './pages/Admin';
import Automations from './pages/Automations';
import Billing from './pages/Billing';
import Contacts from './pages/Contacts';
import Developers from './pages/Developers';
import { Login, Signup } from './pages/Auth';
import Messages from './pages/Messages';
import Overview from './pages/Overview';
import Payments from './pages/Payments';
import Phones from './pages/Phones';
import Replies from './pages/Replies';
import Send from './pages/Send';
import Settings from './pages/Settings';
import Templates from './pages/Templates';
import { Icon, Mark } from './ui';

const AuthCtx = createContext<{ user: User; setUser: (u: User | null) => void } | null>(null);
export const useAuth = () => useContext(AuthCtx)!;

const NAV = [
  { to: '/', icon: 'home', label: 'Overview', end: true },
  { to: '/send', icon: 'send', label: 'Send' },
  { to: '/messages', icon: 'list', label: 'Messages' },
  { to: '/replies', icon: 'reply', label: 'Replies' },
  { to: '/payments', icon: 'wallet', label: 'Payments' },
  { to: '/contacts', icon: 'users', label: 'Contacts' },
  { to: '/templates', icon: 'file', label: 'Templates' },
  { to: '/automations', icon: 'clock', label: 'Automations' },
  { to: '/phones', icon: 'phone', label: 'Phones' },
  { to: '/developers', icon: 'code', label: 'Developers' },
  { to: '/billing', icon: 'card', label: 'Billing' },
  { to: '/settings', icon: 'settings', label: 'Settings' },
];

export default function App() {
  const [user, setUser] = useState<User | null | undefined>(undefined);

  useEffect(() => {
    get<{ user: User }>('/api/auth/me').then((r) => setUser(r.user)).catch(() => setUser(null));
    const onLogout = () => setUser(null);
    window.addEventListener('relayon:logout', onLogout);
    return () => window.removeEventListener('relayon:logout', onLogout);
  }, []);

  if (user === undefined) {
    return (
      <div className="auth">
        <Mark size={48} />
      </div>
    );
  }

  if (!user) {
    return (
      <Routes>
        <Route path="/signup" element={<Signup onDone={setUser} />} />
        <Route path="*" element={<Login onDone={setUser} />} />
      </Routes>
    );
  }

  return (
    <AuthCtx.Provider value={{ user, setUser }}>
      <Shell user={user} />
    </AuthCtx.Provider>
  );
}

function Shell({ user }: { user: User }) {
  const nav = useNavigate();
  const { setUser } = useAuth();
  const items = user.role === 'admin' ? [...NAV, { to: '/admin', icon: 'shield', label: 'Admin' }] : NAV;

  async function logout() {
    await post('/api/auth/logout').catch(() => {});
    setUser(null);
    nav('/');
  }

  const links = items.map((n) => (
    <NavLink key={n.to} to={n.to} end={'end' in n ? n.end : false} className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}>
      <Icon name={n.icon} />
      <span>{n.label}</span>
    </NavLink>
  ));

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">
          <Mark size={26} />
          Relayon
        </div>
        {links}
        <div className="sidebar-foot">
          <div className="faint small" style={{ overflow: 'hidden', textOverflow: 'ellipsis' }}>{user.email}</div>
          <button className="btn ghost small" style={{ marginTop: 8, paddingLeft: 0 }} onClick={logout}>
            <Icon name="logout" /> Log out
          </button>
        </div>
      </aside>
      <main className="main">
        <div className="mobile-top">
          <div className="brand" style={{ padding: 0 }}>
            <Mark size={24} /> Relayon
          </div>
          <button className="btn small" onClick={logout}>Log out</button>
        </div>
        <Routes>
          <Route path="/" element={<Overview />} />
          <Route path="/send" element={<Send />} />
          <Route path="/messages" element={<Messages />} />
          <Route path="/replies" element={<Replies />} />
          <Route path="/payments" element={<Payments />} />
          <Route path="/contacts" element={<Contacts />} />
          <Route path="/templates" element={<Templates />} />
          <Route path="/automations" element={<Automations />} />
          <Route path="/phones" element={<Phones />} />
          <Route path="/developers" element={<Developers />} />
          <Route path="/billing" element={<Billing />} />
          <Route path="/settings" element={<Settings />} />
          {user.role === 'admin' && <Route path="/admin" element={<Admin />} />}
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
      <nav className="mobile-bar">{links}</nav>
    </div>
  );
}
