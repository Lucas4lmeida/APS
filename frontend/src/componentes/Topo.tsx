import { DESTINOS, DESTINOS_ADMIN, type Destino, type DestinoAdmin } from '../navegacao'
import type { Usuario } from '../tipos'

export function Marca() {
  return (
    <div className="marca">
      <span className="marca-icone" aria-hidden>
        <svg viewBox="0 0 24 24" width="18" height="18">
          <path
            d="M4 6.5c2.8-1.1 5.4-1.1 8 .6v12c-2.6-1.7-5.2-1.7-8-.6zM20 6.5c-2.8-1.1-5.4-1.1-8 .6v12c2.6-1.7 5.2-1.7 8-.6z"
            fill="none"
            stroke="currentColor"
            strokeWidth="1.6"
            strokeLinejoin="round"
          />
        </svg>
      </span>
      <span className="marca-nome">Fluxograma Acadêmico</span>
      <span className="marca-sub">Planejamento acadêmico</span>
    </div>
  )
}

export function Topo({
  usuario,
  aoSair,
  mostrarNavegacao,
  destino,
}: {
  usuario: Usuario
  aoSair: () => void
  mostrarNavegacao: boolean
  destino?: Destino | DestinoAdmin
}) {
  const admin = usuario.papel === 'ADMIN_INSTITUCIONAL'
  const destinos = admin ? DESTINOS_ADMIN : DESTINOS
  const iniciais = usuario.nome
    .split(' ')
    .filter(Boolean)
    .slice(0, 2)
    .map((p) => p[0]?.toUpperCase())
    .join('')

  return (
    <header className="topo">
      <Marca />
      {mostrarNavegacao && (
        <nav className="destinos" aria-label={admin ? 'Navegação da administração' : 'Navegação do aluno'}>
          {destinos.map((d) => (
            <a
              key={d.id}
              href={`#/${d.id}`}
              className={d.id === destino ? 'destino ativo' : 'destino'}
              aria-current={d.id === destino ? 'page' : undefined}
            >
              {d.nome}
            </a>
          ))}
        </nav>
      )}
      <div className="perfil">
        <span className="avatar" aria-hidden>
          {iniciais}
        </span>
        <span className="perfil-texto">
          <strong>{usuario.nome}</strong>
          <small>{usuario.matricula ?? usuario.email}</small>
        </span>
        <button type="button" className="botao-link" onClick={aoSair}>
          Sair
        </button>
      </div>
    </header>
  )
}
