import type { CSSProperties } from 'react'
import { NOME_ESTADO } from '../rotulos'
import type { Disciplina } from '../tipos'

export type Destaque = 'selecionada' | 'pre' | 'pre-indireto' | 'libera' | 'libera-indireto'

const NOME_DESTAQUE: Record<Exclude<Destaque, 'selecionada'>, string> = {
  pre: 'Pré-requisito',
  'pre-indireto': 'Pré-req. indireto',
  libera: 'Libera',
  'libera-indireto': 'Libera depois',
}

export function rotuloEstado(d: Disciplina) {
  const estado = d.estado ?? 'BLOQUEADA'
  if (d.tipo === 'EXTERNA') return estado === 'CURSADA' ? 'Cumprido' : 'Pendente'
  return NOME_ESTADO[estado]
}

/** Selo de semestre planejado na simulação, na cor escolhida pelo aluno. */
export type Pino = { texto: string; cor: string; aviso?: string }

export function CartaoDisciplina({
  disciplina: d,
  destaque,
  esmaecida,
  aoClicar,
  rotulo,
  pino,
  desabilitada,
  dica,
  detalhe,
}: {
  disciplina: Disciplina
  destaque?: Destaque
  esmaecida: boolean
  aoClicar: () => void
  /** Texto no lugar do estado (a simulação diz "Disponível em 2026.2", por exemplo). */
  rotulo?: string
  pino?: Pino
  /** Não pode ser escolhida; o clique não faz nada. */
  desabilitada?: boolean
  dica?: string
  /** Linhas extras abaixo do nome (horário e professor da oferta, na matrícula). */
  detalhe?: string[]
}) {
  const estado = (d.estado ?? 'BLOQUEADA').toLowerCase()
  const classes = [
    'cartao',
    `estado-${estado}`,
    `tipo-${d.tipo.toLowerCase()}`,
    destaque ? `destaque-${destaque}` : '',
    esmaecida ? 'esmaecida' : '',
    pino ? 'com-pino' : '',
    pino?.aviso ? 'com-aviso' : '',
    desabilitada ? 'desabilitada' : '',
  ]
    .filter(Boolean)
    .join(' ')

  return (
    <button
      type="button"
      className={classes}
      style={pino ? ({ '--cor-pino': pino.cor } as CSSProperties) : undefined}
      onClick={(e) => {
        e.stopPropagation()
        if (!desabilitada) aoClicar()
      }}
      aria-pressed={pino ? true : destaque === 'selecionada'}
      aria-disabled={desabilitada || undefined}
      title={[`${d.codigo} — ${d.nome}`, pino?.aviso, dica].filter(Boolean).join('\n')}
    >
      <span className="cartao-estado">
        <span className="ponto" aria-hidden />
        {rotulo ?? rotuloEstado(d)}
      </span>
      <span className="cartao-codigo">{d.codigo}</span>
      <span className="cartao-nome">{d.nome}</span>
      {detalhe?.map((linha) => (
        <span key={linha} className="cartao-detalhe">
          {linha}
        </span>
      ))}
      <span className="cartao-rodape">
        <span>{d.preRequisitos.length ? `${d.preRequisitos.length} pré` : 'sem pré'}</span>
        <span>{d.creditos} cr</span>
        {d.libera.length > 0 && <span>libera {d.libera.length}</span>}
      </span>
      {destaque && destaque !== 'selecionada' && <span className="cartao-marca">{NOME_DESTAQUE[destaque]}</span>}
      {pino && (
        <span className="cartao-pino">
          {pino.aviso && '⚠ '}
          {pino.texto}
        </span>
      )}
    </button>
  )
}
