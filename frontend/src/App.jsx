import { useEffect, useState, useCallback } from 'react';
import { initAuth, keycloak, login, logout } from './auth';
import { api } from './api';
import Landing from './pages/Landing.jsx';
import Dashboard from './pages/Dashboard.jsx';
import Preguntas from './pages/Preguntas.jsx';
import NuevaPregunta from './pages/NuevaPregunta.jsx';
import Revisiones from './pages/Revisiones.jsx';
import DiagnosticBar from './components/DiagnosticBar.jsx';

const NAV = [
  { id: 'inicio', label: 'Inicio' },
  { id: 'preguntas', label: 'Preguntas' },
  { id: 'nueva', label: 'Nueva pregunta', roles: ['DOCENTE', 'ADMIN'] },
  { id: 'revisiones', label: 'Revisiones' },
];

const routeFromHash = () => (window.location.hash || '#inicio').replace('#', '') || 'inicio';

export default function App() {
  const [ready, setReady] = useState(false);
  const [authenticated, setAuthenticated] = useState(false);
  const [me, setMe] = useState(null);
  const [error, setError] = useState(null);
  const [route, setRoute] = useState(routeFromHash());
  const [toast, setToast] = useState(null);

  useEffect(() => {
    initAuth()
      .then((ok) => setAuthenticated(ok))
      .catch(() => setError('No se pudo conectar con Keycloak. Verifica que esté levantado en el puerto 8180.'))
      .finally(() => setReady(true));
  }, []);

  useEffect(() => {
    if (!authenticated) return;
    api.me().then(setMe).catch((e) => setError(e.message));
  }, [authenticated]);

  useEffect(() => {
    const onHash = () => setRoute(routeFromHash());
    window.addEventListener('hashchange', onHash);
    return () => window.removeEventListener('hashchange', onHash);
  }, []);

  const notify = useCallback((message, kind = 'ok') => {
    setToast({ message, kind });
    setTimeout(() => setToast(null), 4500);
  }, []);

  const roles = (me?.roles || []).map((r) => r.replace('ROLE_', ''));
  const hasRole = (...allowed) => roles.some((r) => allowed.includes(r));

  if (!ready) return <div className="center-screen"><div className="spinner" /><p>Conectando con Keycloak…</p></div>;
  if (!authenticated) return <Landing onLogin={login} error={error} />;

  const username = me?.username || keycloak.tokenParsed?.preferred_username || '…';
  const nav = NAV.filter((n) => !n.roles || hasRole(...n.roles));
  const go = (id) => { window.location.hash = id; };

  let page;
  switch (route) {
    case 'preguntas': page = <Preguntas hasRole={hasRole} notify={notify} go={go} />; break;
    case 'nueva': page = hasRole('DOCENTE', 'ADMIN')
      ? <NuevaPregunta notify={notify} go={go} />
      : <div className="card"><h2>Acceso restringido</h2><p>Solo los roles DOCENTE y ADMIN pueden crear preguntas (el Gateway respondería 403).</p></div>; break;
    case 'revisiones': page = <Revisiones notify={notify} />; break;
    default: page = <Dashboard me={me} roles={roles} go={go} hasRole={hasRole} />;
  }

  return (
    <div className="app">
      <header className="topbar">
        <div className="brand"><span className="logo">📘</span><div><strong>Banco de Preguntas</strong><small>Saber PRO · Universidad del Cauca</small></div></div>
        <nav>
          {nav.map((n) => (
            <a key={n.id} href={`#${n.id}`} className={route === n.id || (n.id === 'inicio' && !NAV.some((x) => x.id === route)) ? 'active' : ''}>{n.label}</a>
          ))}
        </nav>
        <div className="user">
          <div className="user-info"><strong>{username}</strong><span>{roles.map((r) => <em key={r} className={`role role-${r}`}>{r}</em>)}</span></div>
          <button className="btn ghost" onClick={logout}>Salir</button>
        </div>
      </header>
      {error && <div className="banner error">{error}</div>}
      <main>{page}</main>
      {toast && <div className={`toast ${toast.kind}`}>{toast.message}</div>}
      <DiagnosticBar />
    </div>
  );
}
