export default function EstadoBadge({ estado }) {
  const label = { BORRADOR: 'Borrador', PENDIENTE_REVISION: 'Pendiente de revisión' }[estado] || estado;
  return <span className={`badge badge-${estado}`}>{label}</span>;
}
