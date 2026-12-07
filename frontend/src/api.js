import { config } from './config';
import { getToken } from './auth';

/** Última metadata de red observada (para el panel de diagnóstico). */
export const lastCall = { listeners: new Set(), data: null };
function publish(data) {
  lastCall.data = data;
  lastCall.listeners.forEach((fn) => fn(data));
}

export class ApiError extends Error {
  constructor(status, message, body) {
    super(message);
    this.status = status;
    this.body = body;
  }
}

const FRIENDLY = {
  400: 'La solicitud no es válida. Revisa los datos ingresados.',
  401: 'Tu sesión expiró o no estás autenticado. Vuelve a iniciar sesión.',
  403: 'Tu rol no tiene permiso para realizar esta operación.',
  404: 'El recurso solicitado no existe.',
  429: 'Demasiadas solicitudes. El API Gateway aplicó límite de tasa; espera unos segundos.',
  503: 'El servicio no está disponible temporalmente (Circuit Breaker abierto).',
};

async function request(path, { method = 'GET', body, auth = true } = {}) {
  const headers = { Accept: 'application/json' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (auth) {
    const token = await getToken();
    if (token) headers.Authorization = `Bearer ${token}`;
  }
  const started = performance.now();
  let res;
  try {
    res = await fetch(`${config.API_URL}${path}`, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
  } catch {
    publish({ method, path, status: 0, ms: Math.round(performance.now() - started) });
    throw new ApiError(0, 'No se pudo contactar al API Gateway. ¿Está levantado en ' + config.API_URL + '?');
  }

  publish({
    method,
    path,
    status: res.status,
    ms: Math.round(performance.now() - started),
    correlationId: res.headers.get('X-Correlation-Id'),
    rateLimit: res.headers.get('X-RateLimit-Limit'),
    rateRemaining: res.headers.get('X-RateLimit-Remaining'),
    retryAfter: res.headers.get('Retry-After'),
  });

  const text = await res.text();
  let data = null;
  if (text) {
    try { data = JSON.parse(text); } catch { data = text; }
  }
  if (!res.ok) {
    const detail = data && typeof data === 'object' ? data.message || data.error : null;
    const base = FRIENDLY[res.status] || `Error HTTP ${res.status}`;
    throw new ApiError(res.status, detail && res.status === 400 ? detail : base, data);
  }
  return data;
}

export const api = {
  health: () => request('/actuator/health', { auth: false }),
  me: () => request('/api/auth/me'),
  listarPreguntas: () => request('/api/preguntas'),
  obtenerPregunta: (id) => request(`/api/preguntas/${id}`),
  crearPregunta: (payload) => request('/api/preguntas', { method: 'POST', body: payload }),
  enviarRevision: (id) => request(`/api/preguntas/${id}/enviar-revision`, { method: 'POST' }),
  validarPregunta: (payload) => request('/api/validaciones/preguntas', { method: 'POST', body: payload }),
  listarRevisiones: () => request('/api/revisiones'),
  obtenerRevision: (preguntaId) => request(`/api/revisiones/${preguntaId}`),
};

/** Normaliza campos que pueden venir como string o como {texto}. */
export const texto = (v) => (v && typeof v === 'object' ? v.texto : v) ?? '';
