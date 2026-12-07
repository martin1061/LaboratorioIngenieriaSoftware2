import { useEffect, useState } from 'react';
import { api } from '../api';

const fmt = (iso) => (iso ? new Date(iso).toLocaleString('es-CO') : '—');

export default function Revisiones({ notify }) {
  const [items, setItems] = useState(null);
  const [error, setError] = useState(null);
  const [q, setQ] = useState('');

  const load = () => { setError(null); api.listarRevisiones().then(setItems).catch((e) => setError(e.message)); };
  useEffect(load, []);

  const buscar = async (e) => {
    e.preventDefault();
    if (!q.trim()) return load();
    try { setItems([await api.obtenerRevision(q.trim())]); setError(null); }
    catch (err) { setItems([]); notify(err.status === 404 ? 'Aún no existe comprobante para esa pregunta (el evento puede estar en proceso).' : err.message, 'error'); }
  };

  return (
    <>
      <div className="page-head"><h1>Revisiones procesadas</h1><button className="btn ghost" onClick={load}>↻ Actualizar</button></div>
      <p className="muted">Comprobantes generados por <em>lifecycle-service</em> al consumir los eventos de RabbitMQ.</p>
      <form className="row search" onSubmit={buscar}>
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Buscar por Id de pregunta (UUID)" />
        <button className="btn">Buscar</button>
      </form>
      {error && <div className="banner error">{error}</div>}
      {!items && !error && <div className="spinner" />}
      {items && items.length === 0 && <div className="card empty">Sin comprobantes todavía.</div>}
      {items && items.length > 0 && (
        <div className="card table-wrap">
          <table>
            <thead><tr><th>Pregunta</th><th>Estado</th><th>Evento</th><th>Procesado</th></tr></thead>
            <tbody>
              {items.map((r) => (
                <tr key={r.eventId}>
                  <td><code>{r.preguntaId}</code></td>
                  <td><span className="badge badge-PENDIENTE_REVISION">{r.estado}</span></td>
                  <td><code>{String(r.eventId).slice(0, 8)}…</code></td>
                  <td>{fmt(r.processedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  );
}
