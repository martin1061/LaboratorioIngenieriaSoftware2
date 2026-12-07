export default function Landing({ onLogin, error }) {
  return (
    <div className="landing">
      <div className="landing-card">
        <div className="logo big">📘</div>
        <h1>Banco de Preguntas Saber PRO</h1>
        <p className="muted">Ingeniería de Software II · Universidad del Cauca · 2026-2</p>
        <p>Gestiona preguntas de selección múltiple, valídalas y envíalas a revisión. El acceso está protegido con <strong>Keycloak (OAuth2 / OIDC)</strong> y el <strong>API Gateway</strong>.</p>
        {error && <div className="banner error">{error}</div>}
        <button className="btn primary lg" onClick={onLogin}>Iniciar sesión con Keycloak</button>
        <details className="demo">
          <summary>Usuarios de prueba (entorno de desarrollo)</summary>
          <table>
            <thead><tr><th>Usuario</th><th>Contraseña</th><th>Rol</th></tr></thead>
            <tbody>
              <tr><td>prof.perez</td><td>Docente123*</td><td>DOCENTE</td></tr>
              <tr><td>rev.gomez</td><td>Revisor123*</td><td>REVISOR</td></tr>
              <tr><td>admin.saberpro</td><td>Admin123*</td><td>ADMIN</td></tr>
            </tbody>
          </table>
        </details>
      </div>
    </div>
  );
}
