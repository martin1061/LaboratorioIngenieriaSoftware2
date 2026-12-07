import { useEffect, useState } from 'react';
import { api } from '../api';

const PERMISOS = [
  ['Listar / consultar preguntas', ['DOCENTE', 'REVISOR', 'ADMIN']],
  ['Crear preguntas y validar contenido', ['DOCENTE', 'ADMIN']],
  ['Enviar pregunta a revisión', ['DOCENTE', 'ADMIN']],
  ['Consultar comprobantes de revisión', ['DOCENTE', 'REVISOR', 'ADMIN']],
];

export default function Dashboard({ me, roles, go, hasRole }) {
  const [health, setHealth] = useState(null);
  const [stats, setStats] = useState(null);

  useEffect(() => {
    api.health().then(setHealth).catch(() => setHealth({ status: 'DOWN' }));
    Promise.all([api.listarPreguntas(), api.listarRevisiones()])
      .then(([p, r]) => setStats({
        total: p.length,
        borrador: p.filter((x) => x.estado === 'BORRADOR').length,
        pendientes: p.filter((x) => x.estado === 'PENDIENTE_REVISION').length,
        revisiones: r.length,
      }))
      .catch(() => setStats(null));
  }, []);

  return (
    <>
      <section className="hero">
        <h1>Hola, {me?.username || '…'} 👋</h1>
        <p>{me?.email}</p>
        <div className="row">{roles.map((r) => <em key={r} className={`role role-${r}`}>{r}</em>)}</div>
      </section>

      <section className="grid4">
        <Stat label="Preguntas" value={stats?.total} onClick={() => go('preguntas')} />
        <Stat label="En borrador" value={stats?.borrador} />
        <Stat label="Pendientes de revisión" value={stats?.pendientes} />
        <Stat label="Revisiones procesadas" value={stats?.revisiones} onClick={() => go('revisiones')} />
      </section>

      <section className="grid2">
        <div className="card">
          <h2>Tus permisos (RBAC en el Gateway)</h2>
          <ul className="perms">
            {PERMISOS.map(([label, allowed]) => {
              const ok = hasRole(...allowed);
              return <li key={label} className={ok ? 'yes' : 'no'}><span>{ok ? '✔' : '✖'}</span>{label}</li>;
            })}
          </ul>
        </div>
        <div className="card">
          <h2>Estado de la plataforma</h2>
          <p>API Gateway: <span className={`pill ${health?.status === 'UP' ? 'ok' : 'bad'}`}>{health?.status || '…'}</span></p>
          <p className="muted small">Todas las llamadas del navegador pasan por el único punto de entrada (:8080); el frontend nunca habla directamente con los microservicios.</p>
          <p className="muted small">El pie de página muestra el <code>X-Correlation-Id</code> y el consumo del <em>rate limit</em> de cada petición.</p>
        </div>
      </section>
    </>
  );
}

function Stat({ label, value, onClick }) {
  return (
    <div className={`stat ${onClick ? 'clickable' : ''}`} onClick={onClick}>
      <strong>{value ?? '–'}</strong><span>{label}</span>
    </div>
  );
}
