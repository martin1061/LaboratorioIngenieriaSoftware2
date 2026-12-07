import { useEffect, useState } from 'react';
import { lastCall } from '../api';

/** Muestra la telemetría del borde: estado, latencia, X-Correlation-Id y rate limit. */
export default function DiagnosticBar() {
  const [d, setD] = useState(lastCall.data);
  useEffect(() => {
    lastCall.listeners.add(setD);
    return () => lastCall.listeners.delete(setD);
  }, []);
  if (!d) return <footer className="diag"><span>API Gateway: sin llamadas aún</span></footer>;
  const cls = d.status >= 200 && d.status < 300 ? 'ok' : 'bad';
  return (
    <footer className="diag" title="Datos del API Gateway para la última petición">
      <span className={`pill ${cls}`}>{d.status || 'ERR'}</span>
      <code>{d.method} {d.path}</code>
      <span>{d.ms} ms</span>
      {d.correlationId && <span>X-Correlation-Id: <code>{d.correlationId.slice(0, 8)}…</code></span>}
      {d.rateLimit && <span>Rate limit: <code>{d.rateRemaining}/{d.rateLimit}</code></span>}
      {d.retryAfter && <span>Retry-After: {d.retryAfter}s</span>}
    </footer>
  );
}
