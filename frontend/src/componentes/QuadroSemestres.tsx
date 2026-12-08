import type { ReactNode } from 'react'
import { ordinalSemestre } from '../rotulos'
import type { Disciplina, FluxoDetalhe } from '../tipos'

/** Linhas por semestre do fluxo, como na matriz; usado na simulação e na matrícula do período. */
export function QuadroSemestres({
  fluxo,
  cartao,
  sobreOptativas,
}: {
  fluxo: FluxoDetalhe
  cartao: (d: Disciplina) => ReactNode
  sobreOptativas?: string
}) {
  return (
    <div className="linhas">
      {fluxo.semestres.map((s) => (
        <div className="linha-semestre" key={s.numero}>
          <div className="rotulo-semestre">
            <h3>{ordinalSemestre(s.numero)}</h3>
            {s.titulo && <p>{s.titulo}</p>}
            <small>
              {s.disciplinas.length} {s.disciplinas.length === 1 ? 'disciplina' : 'disciplinas'}
            </small>
          </div>
          <div className="cartoes">{s.disciplinas.map(cartao)}</div>
        </div>
      ))}

      {fluxo.optativas.length > 0 && (
        <div className="linha-semestre optativas">
          <div className="rotulo-semestre">
            <h3>Optativas</h3>
            {sobreOptativas && <p>{sobreOptativas}</p>}
            <small>{fluxo.optativas.length} no catálogo</small>
          </div>
          <div className="cartoes">{fluxo.optativas.map(cartao)}</div>
        </div>
      )}

      {fluxo.externas.length > 0 && (
        <div className="linha-semestre externas">
          <div className="rotulo-semestre">
            <h3>Externos</h3>
            <p>Pré-requisitos de fora do fluxo</p>
            <small>não entram no planejamento</small>
          </div>
          <div className="cartoes">{fluxo.externas.map(cartao)}</div>
        </div>
      )}
    </div>
  )
}
