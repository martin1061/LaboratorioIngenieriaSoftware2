import { useState } from 'react';
import { api } from '../api';

const vacia = () => [0, 1, 2, 3].map(() => ({ texto: '', correcta: false }));

export default function NuevaPregunta({ notify, go }) {
  const [enunciado, setEnunciado] = useState('');
  const [justificacion, setJustificacion] = useState('');
  const [opciones, setOpciones] = useState(vacia());
  const [correcta, setCorrecta] = useState(null);
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState(null);

  const payload = () => ({
    enunciado,
    justificacion,
    opciones: opciones.map((o, i) => ({ texto: o.texto, correcta: i === correcta })),
  });

  const problemas = [];
  if (!enunciado.trim()) problemas.push('El enunciado es obligatorio.');
  if (justificacion.trim().length < 15) problemas.push('La justificación debe tener al menos 15 caracteres.');
  if (opciones.some((o) => !o.texto.trim())) problemas.push('Las 4 opciones deben tener texto para poder enviarse a revisión.');
  if (correcta === null) problemas.push('Marca la opción correcta (debe haber exactamente una).');

  const setTexto = (i, v) => setOpciones((prev) => prev.map((o, k) => (k === i ? { ...o, texto: v } : o)));

  const validar = async () => {
    setBusy(true); setMsg(null);
    try {
      const r = await api.validarPregunta(payload());
      setMsg({ kind: 'ok', text: r.valida ? 'Validation Service: estructura técnica válida ✔' : r.errores.join(' · ') });
    } catch (e) { setMsg({ kind: 'error', text: e.message }); }
    finally { setBusy(false); }
  };

  const guardar = async (e) => {
    e.preventDefault();
    setBusy(true); setMsg(null);
    try {
      await api.crearPregunta(payload());
      notify('Pregunta creada en estado BORRADOR.');
      go('preguntas');
    } catch (err) { setMsg({ kind: 'error', text: err.message }); }
    finally { setBusy(false); }
  };

  return (
    <>
      <div className="page-head"><h1>Nueva pregunta</h1></div>
      <form className="card form" onSubmit={guardar}>
        <label>Enunciado
          <textarea rows={3} maxLength={4000} value={enunciado} onChange={(e) => setEnunciado(e.target.value)} placeholder="¿Qué permite la arquitectura hexagonal?" />
        </label>

        <fieldset>
          <legend>Opciones de respuesta <small>(marca la correcta)</small></legend>
          {opciones.map((o, i) => (
            <div className="opt" key={i}>
              <input type="radio" name="correcta" checked={correcta === i} onChange={() => setCorrecta(i)} aria-label={`Opción ${'ABCD'[i]} correcta`} />
              <span className="letter">{'ABCD'[i]}</span>
              <input type="text" maxLength={2000} value={o.texto} onChange={(e) => setTexto(i, e.target.value)} placeholder={`Texto de la opción ${'ABCD'[i]}`} />
            </div>
          ))}
        </fieldset>

        <label>Justificación <small>(mín. 15 caracteres)</small>
          <textarea rows={3} maxLength={4000} value={justificacion} onChange={(e) => setJustificacion(e.target.value)} placeholder="Explica por qué la opción marcada es la correcta." />
        </label>

        {problemas.length > 0 && (
          <ul className="hints">{problemas.map((p) => <li key={p}>{p}</li>)}</ul>
        )}
        {msg && <div className={`banner ${msg.kind}`}>{msg.text}</div>}

        <div className="row end">
          <button type="button" className="btn ghost" onClick={() => go('preguntas')}>Cancelar</button>
          <button type="button" className="btn" disabled={busy || !enunciado.trim()} onClick={validar}>Validar contenido</button>
          <button type="submit" className="btn primary" disabled={busy || !enunciado.trim()}>Guardar borrador</button>
        </div>
        <p className="small muted">Un borrador puede guardarse con opciones incompletas; para enviarlo a revisión se exigen exactamente 4 opciones y 1 correcta (regla del dominio).</p>
      </form>
    </>
  );
}
