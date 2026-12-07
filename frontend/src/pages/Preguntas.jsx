import { useEffect, useState } from 'react';
import { api, texto } from '../api';
import EstadoBadge from '../components/EstadoBadge.jsx';

export default function Preguntas({ hasRole, notify, go }) {
  const [items, setItems] = useState(null);
  const [error, setError] = useState(null);
  const [selected, setSelected] = useState(null);
  const [busy, setBusy] = useState(false);
  const canEdit = hasRole('DOCENTE', 'ADMIN');

  const load = () => {
    setError(null);
    api.listarPreguntas().then(setItems).catch((e) => setError(e.message));
  };
  useEffect(load, []);

  const enviar = async (id) => {
    setBusy(true);
    try {
      const updated = await api.enviarRevision(id);
      notify('Pregunta enviada a revisión. El evento fue publicado en RabbitMQ.');
      setSelected(updated);
      load();
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <div className="page-head">
        <h1>Preguntas</h1>
        <div className="row">
          <button className="btn ghost" onClick={load}>↻ Actualizar</button>
          {canEdit && <button className="btn primary" onClick={() => go('nueva')}>+ Nueva pregunta</button>}
        </div>
      </div>
      {error && <div className="banner error">{error}</div>}
      {!items && !error && <div className="spinner" />}
      {items && items.length === 0 && <div className="card empty">Aún no hay preguntas. {canEdit && 'Crea la primera.'}</div>}
      {items && items.length > 0 && (
        <div className="card table-wrap">
          <table>
            <thead><tr><th>Enunciado</th><th>Estado</th><th>Id</th><th /></tr></thead>
            <tbody>
              {items.map((p) => (
                <tr key={p.id}>
                  <td className="wide">{texto(p.enunciado)}</td>
                  <td><EstadoBadge estado={p.estado} /></td>
                  <td><code title={p.id}>{p.id.slice(0, 8)}…</code></td>
                  <td><button className="btn small" onClick={() => setSelected(p)}>Ver</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {selected && (
        <div className="modal-back" onClick={() => setSelected(null)}>
          <div className="modal" onClick={(e) => e.stopPropagation()}>
            <div className="page-head">
              <h2>Detalle de la pregunta</h2>
              <EstadoBadge estado={selected.estado} />
            </div>
            <p className="enunciado">{texto(selected.enunciado)}</p>
            <ol className="opciones" type="A">
              {selected.opciones.map((o, i) => (
                <li key={i} className={o.correcta ? 'correcta' : ''}>{o.texto}{o.correcta && <span className="tag">correcta</span>}</li>
              ))}
            </ol>
            <h4>Justificación</h4>
            <p className="muted">{texto(selected.justificacion)}</p>
            <p className="small muted">Id: <code>{selected.id}</code></p>
            <div className="row end">
              <button className="btn ghost" onClick={() => setSelected(null)}>Cerrar</button>
              {canEdit && selected.estado === 'BORRADOR' && (
                <button className="btn primary" disabled={busy} onClick={() => enviar(selected.id)}>
                  {busy ? 'Enviando…' : 'Enviar a revisión'}
                </button>
              )}
            </div>
          </div>
        </div>
      )}
    </>
  );
}
