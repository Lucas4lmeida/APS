import { useEffect, useState, type ReactNode } from 'react'
import { DESTINOS_COORDENADOR, lerParametro, useCaminho } from '../../navegacao'
import type { Usuario } from '../../tipos'
import { useCursos } from './comum'

const CHAVE = 'aps.admin.curso'

function cursoPedido() {
  return Number(lerParametro('curso')) || Number(localStorage.getItem(CHAVE)) || null
}

/**
 * HU01: o admin institucional faz as ações da coordenação em qualquer curso. Usa as mesmas telas
 * do coordenador, com o curso escolhido aqui no lugar do curso do vínculo. A escolha fica guardada
 * porque os links internos dessas telas (#/fluxos, #/painel…) não levam o curso.
 */
export function AdminCoordenacao({
  usuario,
  children,
}: {
  usuario: Usuario
  children: (comoCoordenacao: Usuario) => ReactNode
}) {
  const { cursos, erro } = useCursos()
  const [pedido, setPedido] = useState(cursoPedido)
  const caminho = useCaminho()

  useEffect(() => {
    const aoMudar = () => setPedido(cursoPedido())
    window.addEventListener('hashchange', aoMudar)
    return () => window.removeEventListener('hashchange', aoMudar)
  }, [])

  const curso = cursos?.find((c) => c.id === pedido) ?? cursos?.[0] ?? null
  useEffect(() => {
    if (curso) localStorage.setItem(CHAVE, String(curso.id))
  }, [curso])

  if (erro) {
    return (
      <main className="pagina admin">
        <p className="alerta erro" role="alert">
          {erro}
        </p>
      </main>
    )
  }
  if (!cursos) {
    return (
      <main className="pagina admin">
        <p className="carregando">Carregando…</p>
      </main>
    )
  }
  if (!curso) {
    return (
      <main className="pagina admin">
        <h1>Coordenação</h1>
        <p className="texto-apoio">
          Nenhum curso cadastrado. <a href="#/cursos">Cadastre um curso</a> para gerenciar fluxos, equivalências e
          ofertas.
        </p>
      </main>
    )
  }

  const destino = caminho.split('/')[0]
  return (
    <>
      <div className="admin-coordenacao">
        <label>
          <span>Coordenação de</span>
          <select
            value={curso.id}
            onChange={(e) => {
              // Volta ao painel: um fluxo aberto no editor é do curso anterior.
              window.location.hash = `#/painel?curso=${e.target.value}`
            }}
          >
            {cursos.map((c) => (
              <option key={c.id} value={c.id}>
                {c.codigo} · {c.nome}
              </option>
            ))}
          </select>
        </label>
        <nav aria-label="Áreas da coordenação">
          {DESTINOS_COORDENADOR.map((d) => (
            <a
              key={d.id}
              href={`#/${d.id}`}
              className={d.id === destino ? 'ativo' : undefined}
              aria-current={d.id === destino ? 'page' : undefined}
            >
              {d.nome}
            </a>
          ))}
        </nav>
        <small>Como admin institucional, você faz aqui as mesmas ações da coordenação, em qualquer curso.</small>
      </div>
      <div key={curso.id}>{children({ ...usuario, cursoId: curso.id })}</div>
    </>
  )
}
