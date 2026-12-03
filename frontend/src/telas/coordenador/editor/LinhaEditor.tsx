import { useEffect, useRef, useState, type DragEvent, type KeyboardEvent } from 'react'
import { Icone } from '../../../componentes/Icone'
import type { Disciplina } from '../../../tipos'
import type { Linha } from './useEditorFluxo'

/** Onde o card arrastado vai cair: linha e posição (contando sem o próprio card). */
export interface Destino {
  linha: Linha
  posicao: number
}

export function mesmaLinha(a: Linha, b: Linha) {
  return a.tipo === b.tipo && (a.tipo === 'optativas' || (b.tipo === 'semestre' && a.numero === b.numero))
}

/** Rodapé do card: pré-requisitos, ou o aviso do card. */
function rodape(d: Disciplina, porId: Map<number, Disciplina>, aviso: string | undefined) {
  if (aviso) return aviso
  const requisitos = d.preRequisitos.map((id) => porId.get(id)).filter(Boolean) as Disciplina[]
  const externos = requisitos.filter((r) => r.tipo === 'EXTERNA')
  if (d.tipo === 'OPTATIVA') {
    if (externos.length) return `Pré externo · ${externos.map((r) => r.codigo).join(', ')}`
    return requisitos.length ? `Optativa · pré ${requisitos.map((r) => r.codigo).join(', ')}` : 'Optativa · sem pré'
  }
  return requisitos.length ? `Pré: ${requisitos.map((r) => r.codigo).join(', ')}` : 'Sem pré-requisito'
}

export function LinhaEditor({
  linha,
  titulo,
  subtitulo,
  resumo,
  disciplinas,
  porId,
  avisos,
  selecionada,
  esmaecidas,
  arrastando,
  destino,
  aoSelecionar,
  aoAdicionar,
  aoArrastar,
  aoMarcarDestino,
  aoSoltar,
  aoMoverTeclado,
  aoRenomear,
  aoRemover,
}: {
  linha: Linha
  titulo: string
  subtitulo: string | null
  resumo: string
  disciplinas: Disciplina[]
  porId: Map<number, Disciplina>
  avisos: Map<number, string>
  selecionada: number | null
  esmaecidas: Set<number> | null
  arrastando: number | null
  destino: Destino | null
  aoSelecionar: (id: number) => void
  aoAdicionar: () => void
  aoArrastar: (id: number | null) => void
  aoMarcarDestino: (d: Destino | null) => void
  aoSoltar: () => void
  aoMoverTeclado: (d: Disciplina, direcao: 'esquerda' | 'direita' | 'cima' | 'baixo') => void
  aoRenomear?: (titulo: string | null) => void
  aoRemover?: () => void
}) {
  const trilho = useRef<HTMLDivElement>(null)
  const [escondidos, setEscondidos] = useState(0)
  const [renomeando, setRenomeando] = useState(false)
  const optativas = linha.tipo === 'optativas'

  // "+N →": quantos cards passam da largura visível da linha
  useEffect(() => {
    const el = trilho.current
    if (!el) return
    const contar = () => {
      const limite = el.scrollLeft + el.clientWidth
      setEscondidos(
        [...el.querySelectorAll<HTMLElement>('.ed-cartao')].filter((c) => c.offsetLeft + c.offsetWidth > limite + 4).length,
      )
    }
    contar()
    const observador = new ResizeObserver(contar)
    observador.observe(el)
    el.addEventListener('scroll', contar, { passive: true })
    return () => {
      observador.disconnect()
      el.removeEventListener('scroll', contar)
    }
  }, [disciplinas.length])

  const visiveis = disciplinas.filter((d) => d.id !== arrastando)

  function posicaoNoCard(e: DragEvent, indiceVisivel: number) {
    const caixa = (e.currentTarget as HTMLElement).getBoundingClientRect()
    return e.clientX > caixa.left + caixa.width / 2 ? indiceVisivel + 1 : indiceVisivel
  }

  function aoPassar(e: DragEvent, posicao: number) {
    if (arrastando == null) return
    e.preventDefault()
    e.dataTransfer.dropEffect = 'move'
    if (!destino || !mesmaLinha(destino.linha, linha) || destino.posicao !== posicao) aoMarcarDestino({ linha, posicao })
  }

  const destinoAqui = destino && mesmaLinha(destino.linha, linha) ? destino.posicao : null
  const marcador = (i: number) => destinoAqui === i && <span className="ed-marcador" aria-hidden key={`m${i}`} />

  return (
    <div className={optativas ? 'ed-linha optativas' : 'ed-linha'}>
      <div className="ed-rotulo">
        <h3>{titulo}</h3>
        {renomeando && aoRenomear ? (
          <input
            className="ed-titulo-semestre"
            defaultValue={subtitulo ?? ''}
            autoFocus
            maxLength={100}
            aria-label={`Título do ${titulo}`}
            placeholder="Título (opcional)"
            onBlur={(e) => {
              setRenomeando(false)
              if ((e.target.value.trim() || null) !== (subtitulo || null)) aoRenomear(e.target.value.trim() || null)
            }}
            onKeyDown={(e) => {
              if (e.key === 'Enter') (e.target as HTMLInputElement).blur()
              if (e.key === 'Escape') setRenomeando(false)
            }}
          />
        ) : aoRenomear ? (
          <button
            type="button"
            className={subtitulo ? 'ed-subtitulo' : 'ed-subtitulo vazio'}
            onClick={() => setRenomeando(true)}
            title="Renomear semestre"
          >
            {subtitulo || '+ título'}
          </button>
        ) : (
          <p className="ed-subtitulo">{subtitulo}</p>
        )}
        <small className="coord-mono">{resumo}</small>
        {aoRemover && disciplinas.length === 0 && (
          <button type="button" className="botao-link perigo ed-remover-semestre" onClick={aoRemover}>
            Remover semestre
          </button>
        )}
      </div>

      <div
        className="ed-trilho-caixa"
        onDragOver={(e) => aoPassar(e, visiveis.length)}
        onDragLeave={(e) => {
          if (!e.currentTarget.contains(e.relatedTarget as Node)) aoMarcarDestino(null)
        }}
        onDrop={(e) => {
          e.preventDefault()
          aoSoltar()
        }}
      >
        <div className={escondidos ? 'ed-trilho com-mais' : 'ed-trilho'} ref={trilho}>
          {visiveis.flatMap((d, i) => {
            const aviso = avisos.get(d.id)
            const classes = [
              'ed-cartao',
              optativas ? 'optativa' : '',
              aviso ? 'com-aviso' : '',
              selecionada === d.id ? 'selecionada' : '',
              esmaecidas?.has(d.id) ? 'esmaecida' : '',
            ]
              .filter(Boolean)
              .join(' ')
            return [
              marcador(i),
              <div
                key={d.id}
                role="button"
                tabIndex={0}
                data-disciplina={d.id}
                className={classes}
                draggable
                aria-pressed={selecionada === d.id}
                aria-keyshortcuts="Alt+ArrowLeft Alt+ArrowRight Alt+ArrowUp Alt+ArrowDown"
                title={`${d.codigo} — ${d.nome}. Arraste ou use Alt + setas para mover.`}
                onClick={() => aoSelecionar(d.id)}
                onKeyDown={(e: KeyboardEvent) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault()
                    aoSelecionar(d.id)
                    return
                  }
                  const direcao = { ArrowLeft: 'esquerda', ArrowRight: 'direita', ArrowUp: 'cima', ArrowDown: 'baixo' }[
                    e.key
                  ] as 'esquerda' | 'direita' | 'cima' | 'baixo' | undefined
                  if (e.altKey && direcao) {
                    e.preventDefault()
                    aoMoverTeclado(d, direcao)
                  }
                }}
                onDragStart={(e) => {
                  e.dataTransfer.effectAllowed = 'move'
                  e.dataTransfer.setData('text/plain', String(d.id))
                  // Deixa o navegador tirar a "foto" do card antes de escondê-lo da linha
                  requestAnimationFrame(() => aoArrastar(d.id))
                }}
                onDragEnd={() => aoArrastar(null)}
                onDragOver={(e) => {
                  e.stopPropagation()
                  aoPassar(e, posicaoNoCard(e, i))
                }}
              >
                <span className="ed-cartao-topo">
                  <span className="ed-alca" aria-hidden />
                  <code>{d.codigo}</code>
                  {aviso && <Icone nome="alerta" tamanho={14} />}
                  <span className="coord-mono">{d.cargaHoraria} h</span>
                </span>
                <span className="ed-cartao-nome">{d.nome}</span>
                <span className="ed-cartao-rodape coord-mono">{rodape(d, porId, aviso)}</span>
              </div>,
            ]
          })}
          {marcador(visiveis.length)}
          <button type="button" className="ed-cartao novo" onClick={aoAdicionar} title={`Adicionar disciplina em ${titulo}`}>
            <Icone nome="mais" tamanho={16} />
            {optativas ? 'Optativa' : 'Disciplina'}
          </button>
        </div>
        {escondidos > 0 && (
          <button
            type="button"
            className="ed-mais"
            onClick={() => trilho.current?.scrollBy({ left: trilho.current.clientWidth * 0.8, behavior: 'smooth' })}
            aria-label={`Ver mais ${escondidos} disciplinas de ${titulo}`}
          >
            +{escondidos} <Icone nome="direita" tamanho={14} />
          </button>
        )}
      </div>
    </div>
  )
}
