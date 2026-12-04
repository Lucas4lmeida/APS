import { useCallback, useEffect, useMemo, useState } from 'react'
import { api, ErroApi } from '../api'
import { Dialogo } from '../componentes/Dialogo'
import { hrefDe } from '../navegacao'
import { ordinalSemestre } from '../rotulos'
import {
  concluidasAntesDe,
  disponiveis,
  liberadas,
  primeiroSemestreDoPlano,
  somarSemestre,
} from '../simulacao'
import type { Disciplina, EstadoDisciplina, Fluxograma, PlanejamentoResumo, Usuario } from '../tipos'

type Filtro = 'todos' | 'optativas' | number

/** Parâmetro numérico do hash: #/simulacao?planejamento=12 (Meus planejamentos, T13), #/simulacao?fluxo=3 (HU12). */
function lerId(nome: 'planejamento' | 'fluxo'): number | null {
  const consulta = window.location.hash.split('?')[1]
  const id = Number(new URLSearchParams(consulta).get(nome))
  return Number.isInteger(id) && id > 0 ? id : null
}

const lerPlanejamentoId = () => lerId('planejamento')

/** HU10 e HU15: simulação semestre a semestre, com o que cada seleção desbloqueia (Figma "Simulação de matrícula"). */
export function Simulacao({ usuario }: { usuario: Usuario }) {
  const [planejamentoId, setPlanejamentoId] = useState(lerPlanejamentoId)
  const [fluxoPedido, setFluxoPedido] = useState(() => lerId('fluxo'))
  // HU12: planejamento num fluxo simulado, com o progresso pelas equivalências.
  const [simulado, setSimulado] = useState<{ id: number; nome: string; atual: string } | null>(null)
  const [dados, setDados] = useState<Fluxograma | null>(null)
  const [planejamento, setPlanejamento] = useState<PlanejamentoResumo | null>(null)
  // Semestre em que um planejamento novo começa (o da próxima matrícula do curso)
  const [inicialNovo, setInicialNovo] = useState(() => primeiroSemestreDoPlano([]))
  const [selecao, setSelecao] = useState<number[][]>([[]])
  const [atual, setAtual] = useState(1)
  const [filtro, setFiltro] = useState<Filtro | null>(null)
  const [erro, setErro] = useState<string | null>(null)
  const [detalhesErro, setDetalhesErro] = useState<string[]>([])
  const [avisos, setAvisos] = useState<string[]>([])
  const [carregando, setCarregando] = useState(true)
  const [salvando, setSalvando] = useState(false)
  const [pedindoNome, setPedindoNome] = useState(false)

  useEffect(() => {
    const aoMudar = () => {
      setPlanejamentoId(lerPlanejamentoId())
      setFluxoPedido(lerId('fluxo'))
    }
    window.addEventListener('hashchange', aoMudar)
    return () => window.removeEventListener('hashchange', aoMudar)
  }, [])

  useEffect(() => {
    let cancelado = false
    async function carregar() {
      setCarregando(true)
      setErro(null)
      setDetalhesErro([])
      setAvisos([])
      try {
        const fluxograma = await api.fluxograma(usuario.id)
        const aberto = planejamentoId ? await api.planejamento(planejamentoId) : null
        const fluxoId = aberto ? aberto.planejamento.fluxoId : fluxoPedido
        // Em outro fluxo, a estrutura e os estados vêm da simulação de troca (os mesmos que o back usa).
        const troca = fluxoId && fluxoId !== fluxograma.fluxo.id ? await api.simularTroca(usuario.id, fluxoId) : null
        const periodos = aberto ? null : await api.periodos(fluxograma.fluxo.curso.id).catch(() => [])
        if (cancelado) return
        if (periodos) setInicialNovo(primeiroSemestreDoPlano(periodos))
        setDados(troca ? { ...fluxograma, fluxo: troca.fluxoSimulado, resumo: troca.resumo } : fluxograma)
        setSimulado(
          troca ? { id: troca.fluxoSimulado.id, nome: troca.fluxoSimulado.nome, atual: fluxograma.fluxo.nome } : null,
        )
        if (aberto) {
          // As seleções que deixaram de valer vêm em "problemas": voltam para o semestre delas, marcadas.
          const semestres = aberto.semestres.map((s) => s.disciplinas.map((d) => d.id))
          for (const p of aberto.problemas) {
            while (semestres.length < p.semestre) semestres.push([])
            semestres[p.semestre - 1].push(p.disciplinaId)
          }
          setPlanejamento(aberto.planejamento)
          setSelecao(semestres.length ? semestres : [[]])
          setAvisos(aberto.problemas.map((p) => p.mensagem))
        } else {
          setPlanejamento(null)
          setSelecao([[]])
        }
        setAtual(1)
        setFiltro(null)
      } catch (e) {
        if (!cancelado) setErro(e instanceof ErroApi ? e.message : 'Erro ao carregar a simulação')
      } finally {
        if (!cancelado) setCarregando(false)
      }
    }
    void carregar()
    return () => {
      cancelado = true
    }
  }, [usuario.id, planejamentoId, fluxoPedido])

  const todas = useMemo(() => {
    if (!dados) return []
    return [...dados.fluxo.semestres.flatMap((s) => s.disciplinas), ...dados.fluxo.optativas, ...dados.fluxo.externas]
  }, [dados])

  const porId = useMemo(() => new Map(todas.map((d) => [d.id, d])), [todas])

  const estados = useMemo(() => {
    const mapa = new Map<number, EstadoDisciplina>()
    for (const d of todas) if (d.estado) mapa.set(d.id, d.estado)
    return mapa
  }, [todas])

  // Semestres já concluídos: as cursadas agrupadas pelo semestre do fluxo (arquitetura, seção 3.1).
  const concluidos = useMemo(() => {
    const numeros = new Set<number>()
    for (const d of todas) {
      if (d.tipo === 'OBRIGATORIA' && d.estado === 'CURSADA' && d.semestre) numeros.add(d.semestre)
    }
    return numeros.size
  }, [todas])

  const inicial = planejamento?.semestreInicial ?? inicialNovo
  const selecionadas = selecao[atual - 1] ?? []
  const concluidas = useMemo(() => concluidasAntesDe(atual, estados, selecao), [atual, estados, selecao])
  const abertas = useMemo(() => disponiveis(todas, concluidas), [todas, concluidas])
  const idsAbertas = useMemo(() => new Set(abertas.map((d) => d.id)), [abertas])
  // Selecionadas que não cabem mais neste semestre (ex.: um pré-requisito saiu de um semestre anterior).
  const invalidas = selecionadas.filter((id) => !idsAbertas.has(id)).map((id) => porId.get(id)!).filter(Boolean)
  const validas = selecionadas.filter((id) => idsAbertas.has(id))
  const desbloqueadas = useMemo(() => liberadas(todas, concluidas, validas), [todas, concluidas, validas])

  const numeroNoFluxo = concluidos + atual
  const opcoesFiltro = useMemo(() => {
    const numeros = [...new Set(abertas.filter((d) => d.semestre).map((d) => d.semestre!))].sort((a, b) => a - b)
    return numeros
  }, [abertas])
  const filtroAtivo: Filtro = filtro ?? (opcoesFiltro.includes(numeroNoFluxo) ? numeroNoFluxo : 'todos')
  const listadas = abertas.filter((d) =>
    filtroAtivo === 'todos' ? true : filtroAtivo === 'optativas' ? d.tipo === 'OPTATIVA' : d.semestre === filtroAtivo,
  )

  const creditosSemestre = validas.reduce((soma, id) => soma + (porId.get(id)?.creditos ?? 0), 0)

  // HU15: créditos optativos cursados ou planejados em relação aos exigidos pelo fluxo.
  const optativosPlanejados = selecao.flat().reduce((soma, id) => {
    const d = porId.get(id)
    return d?.tipo === 'OPTATIVA' ? soma + d.creditos : soma
  }, 0)
  const optativosJa = dados ? dados.resumo.creditosOptativosCursados + dados.resumo.creditosOptativosCursando : 0
  const optativosExigidos = dados?.fluxo.creditosOptativosExigidos ?? 0
  const optativosFaltam = Math.max(0, optativosExigidos - optativosJa - optativosPlanejados)

  const alternar = useCallback(
    (id: number) => {
      setSelecao((anterior) => {
        const nova = anterior.map((s) => [...s])
        const semestre = nova[atual - 1]
        if (semestre.includes(id)) {
          nova[atual - 1] = semestre.filter((x) => x !== id)
        } else {
          // Se já estava planejada para um semestre depois, passa para este.
          for (let i = atual; i < nova.length; i++) nova[i] = nova[i].filter((x) => x !== id)
          nova[atual - 1] = [...semestre, id]
        }
        return nova
      })
    },
    [atual],
  )

  function irParaSemestre(k: number) {
    setSelecao((anterior) => {
      const nova = [...anterior]
      while (nova.length < k) nova.push([])
      return nova
    })
    setAtual(k)
    setFiltro(null)
  }

  async function salvar(nome?: string) {
    if (!dados) return
    setSalvando(true)
    setErro(null)
    setDetalhesErro([])
    // Semestres vazios no fim não são guardados.
    const semestres = selecao.map((s) => ({ disciplinas: s }))
    while (semestres.length && semestres[semestres.length - 1].disciplinas.length === 0) semestres.pop()
    try {
      const salvo = planejamento
        ? await api.atualizarPlanejamento(planejamento.id, { semestres })
        : await api.criarPlanejamento(usuario.id, { nome: nome!, semestres, fluxoId: simulado?.id })
      setPedindoNome(false)
      // HU11: Meus planejamentos mostra a confirmação de que foi salvo.
      window.location.hash = `${hrefDe('planejamentos')}?salvo=${salvo.planejamento.id}`
    } catch (e) {
      if (e instanceof ErroApi) {
        if (e.doCampo('nome')) throw e
        setPedindoNome(false)
        setErro(e.message)
        setDetalhesErro(e.detalhes.map((d) => d.mensagem ?? '').filter(Boolean))
      } else {
        setPedindoNome(false)
        setErro('Não foi possível salvar o planejamento')
      }
    } finally {
      setSalvando(false)
    }
  }

  if (carregando) return <main className="pagina"><p className="carregando">Carregando…</p></main>
  if (!dados) {
    return (
      <main className="pagina">
        <p className="alerta erro" role="alert">{erro}</p>
      </main>
    )
  }

  return (
    <main className="pagina simulacao">
      <div className="cabecalho-pagina">
        <div>
          <p className="sobretitulo">{dados.fluxo.curso.nome}</p>
          <h1>Um semestre de cada vez.</h1>
          <p className="texto-apoio">Escolha suas disciplinas e veja como cada decisão abre os próximos caminhos.</p>
        </div>
        {planejamento && <span className="selo selo-principal">• {planejamento.nome}</span>}
      </div>

      {erro && (
        <div className="alerta erro" role="alert">
          {erro}
          {detalhesErro.length > 0 && (
            <ul>
              {detalhesErro.map((d) => (
                <li key={d}>{d}</li>
              ))}
            </ul>
          )}
        </div>
      )}
      {avisos.length > 0 && (
        <div className="alerta info">
          Algumas disciplinas salvas não cabem mais no semestre em que estavam:
          <ul>
            {avisos.map((a) => (
              <li key={a}>{a}</li>
            ))}
          </ul>
        </div>
      )}

      {simulado && (
        <p className="alerta info">
          Planejamento na matriz {simulado.nome}, com o que você já cursou aproveitado pelas equivalências. Seu fluxo
          continua sendo o {simulado.atual} até você{' '}
          <a href={`${hrefDe('troca-de-fluxo')}?fluxo=${simulado.id}`}>confirmar a troca</a>.
        </p>
      )}

      <ol className="passos-simulacao" aria-label="Semestres">
        {Array.from({ length: concluidos }, (_, i) => (
          <li key={`c${i}`} className="passo concluido">
            <span className="passo-marca" aria-hidden>✓</span>
            <span>
              <strong>{somarSemestre(inicial, i - concluidos)}</strong>
              <small>Concluído</small>
            </span>
          </li>
        ))}
        {selecao.map((_, i) => {
          const k = i + 1
          return (
            <li key={`s${k}`} className={k === atual ? 'passo atual' : 'passo'}>
              <button
                type="button"
                onClick={() => irParaSemestre(k)}
                aria-current={k === atual ? 'step' : undefined}
              >
                <span className="passo-marca">{concluidos + k}</span>
                <span>
                  <strong>{somarSemestre(inicial, i)}</strong>
                  <small>{k === atual ? 'Em simulação' : 'Planejado'}</small>
                </span>
              </button>
            </li>
          )
        })}
      </ol>

      <div className="simulacao-corpo">
        <section className="simulacao-lista">
          <div className="simulacao-titulo">
            <h2>Planejando: semestre {numeroNoFluxo}</h2>
            <span className="simulacao-letivo">{somarSemestre(inicial, atual - 1)}</span>
          </div>

          <div className="quadro">
            <div className="simulacao-cabecalho-lista">
              <span>
                {listadas.length} de {abertas.length} disponíveis · Filtro:{' '}
                <select
                  value={String(filtroAtivo)}
                  onChange={(e) => {
                    const v = e.target.value
                    setFiltro(v === 'todos' || v === 'optativas' ? v : Number(v))
                  }}
                  aria-label="Filtrar pelo semestre do fluxo"
                >
                  <option value="todos">todos os semestres</option>
                  {opcoesFiltro.map((n) => (
                    <option key={n} value={n}>
                      {ordinalSemestre(n)}
                    </option>
                  ))}
                  <option value="optativas">optativas</option>
                </select>
              </span>
              <span>Créditos</span>
            </div>

            <ul className="simulacao-itens">
              {invalidas.map((d) => (
                <LinhaDisciplina
                  key={d.id}
                  disciplina={d}
                  marcada
                  aviso={motivo(d, estados, concluidas, porId)}
                  porId={porId}
                  aoAlternar={alternar}
                />
              ))}
              {listadas.map((d) => (
                <LinhaDisciplina
                  key={d.id}
                  disciplina={d}
                  marcada={validas.includes(d.id)}
                  porId={porId}
                  aoAlternar={alternar}
                />
              ))}
              {listadas.length === 0 && invalidas.length === 0 && (
                <li className="simulacao-vazio">Nenhuma disciplina disponível com este filtro.</li>
              )}
            </ul>

            <div className="simulacao-total">
              <span>
                {validas.length} {validas.length === 1 ? 'disciplina selecionada' : 'disciplinas selecionadas'}
              </span>
              <span className="simulacao-creditos">{creditosSemestre} créditos</span>
            </div>
          </div>

          <p className="nota">Você pode ajustar esta seleção antes de salvar. Nenhuma matrícula será realizada.</p>
          <p className="nota">
            Optativas: {optativosJa + optativosPlanejados} de {optativosExigidos} créditos exigidos já cursados ou
            planejados
            {optativosFaltam > 0 ? ` · faltam ${optativosFaltam}` : ''}.
          </p>
        </section>

        <aside className="simulacao-desbloqueios">
          <span className="icone-desbloqueio" aria-hidden>
            <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="1.6">
              <rect x="5" y="11" width="14" height="9" rx="2" />
              <path d="M8 11V8a4 4 0 0 1 7.5-2" strokeLinecap="round" />
            </svg>
          </span>
          <h2>Isso vai desbloquear</h2>
          <p className="texto-apoio">
            {desbloqueadas.length === 0
              ? 'Com a seleção atual, nenhuma disciplina nova ficaria disponível nos próximos semestres.'
              : `Com a seleção atual, ${desbloqueadas.length} ${
                  desbloqueadas.length === 1 ? 'disciplina ficaria disponível' : 'disciplinas ficariam disponíveis'
                } nos próximos semestres.`}
          </p>
          <ul>
            {desbloqueadas.map((d) => (
              <li key={d.id}>
                <span className="cartao-codigo">{d.codigo}</span>
                <strong>{d.nome}</strong>
                <span className="selo mini estado-disponivel">
                  {d.tipo === 'OPTATIVA' ? 'optativa' : d.semestre ? ordinalSemestre(d.semestre) : ''}
                </span>
                <small>
                  Após concluir:{' '}
                  {d.preRequisitos
                    .filter((r) => validas.includes(r))
                    .map((r) => porId.get(r)?.nome)
                    .join(', ')}
                </small>
              </li>
            ))}
          </ul>
          <p className="nota">Os desbloqueios dependem da aprovação nas disciplinas e da oferta do curso.</p>
        </aside>
      </div>

      <div className="simulacao-acoes">
        <button
          type="button"
          className="botao-link"
          disabled={atual === 1}
          onClick={() => irParaSemestre(atual - 1)}
        >
          ← Semestre anterior
        </button>
        <div>
          <button
            type="button"
            className="botao secundario"
            disabled={salvando}
            onClick={() => (planejamento ? void salvar() : setPedindoNome(true))}
          >
            Salvar planejamento
          </button>
          <button type="button" className="botao primario" onClick={() => irParaSemestre(atual + 1)}>
            Avançar para o próximo semestre →
          </button>
        </div>
      </div>

      <p className="rodape-pagina">Seu caminho, com mais clareza. A simulação não substitui a matrícula oficial.</p>

      <DialogoNome
        aberto={pedindoNome}
        salvando={salvando}
        aoFechar={() => setPedindoNome(false)}
        aoSalvar={salvar}
      />
    </main>
  )
}

function motivo(
  d: Disciplina,
  estados: Map<number, EstadoDisciplina>,
  concluidas: Set<number>,
  porId: Map<number, Disciplina>,
) {
  const estado = estados.get(d.id)
  if (estado === 'CURSADA') return 'Já cursada'
  if (estado === 'CURSANDO') return 'Cursando'
  const faltam = d.preRequisitos.filter((r) => !concluidas.has(r)).map((r) => porId.get(r)?.codigo)
  return `Pré-requisito pendente: ${faltam.join(', ')}`
}

function LinhaDisciplina({
  disciplina: d,
  marcada,
  aviso,
  porId,
  aoAlternar,
}: {
  disciplina: Disciplina
  marcada: boolean
  aviso?: string
  porId: Map<number, Disciplina>
  aoAlternar: (id: number) => void
}) {
  const requisitos = d.preRequisitos.map((r) => porId.get(r)?.nome).filter(Boolean)
  return (
    <li className={marcada ? 'simulacao-item marcada' : 'simulacao-item'}>
      <label>
        <input type="checkbox" checked={marcada} onChange={() => aoAlternar(d.id)} />
        <span className="cartao-codigo">{d.codigo}</span>
        <span className="simulacao-item-texto">
          <strong>
            {d.nome}
            {d.tipo === 'OPTATIVA' && <span className="selo mini neutro">optativa</span>}
          </strong>
          <small>{requisitos.length ? `Pré-requisito: ${requisitos.join(', ')}` : 'Sem pré-requisito'}</small>
          {aviso && <small className="simulacao-aviso">{aviso}</small>}
        </span>
        <span className="simulacao-creditos-item">{d.creditos} cr</span>
      </label>
    </li>
  )
}

/** HU11: o planejamento é salvo com um nome. */
function DialogoNome({
  aberto,
  salvando,
  aoFechar,
  aoSalvar,
}: {
  aberto: boolean
  salvando: boolean
  aoFechar: () => void
  aoSalvar: (nome: string) => Promise<void>
}) {
  const [nome, setNome] = useState('')
  const [erro, setErro] = useState<string | null>(null)

  useEffect(() => {
    if (aberto) {
      setNome('')
      setErro(null)
    }
  }, [aberto])

  async function enviar() {
    if (!nome.trim()) {
      setErro('Informe o nome do planejamento')
      return
    }
    try {
      await aoSalvar(nome.trim())
    } catch (e) {
      setErro(e instanceof ErroApi ? e.message : 'Não foi possível salvar')
    }
  }

  return (
    <Dialogo
      titulo="Salvar planejamento"
      aberto={aberto}
      aoFechar={aoFechar}
      acoes={
        <>
          <button type="button" className="botao discreto" onClick={aoFechar}>
            Cancelar
          </button>
          <button type="submit" form="form-salvar-planejamento" className="botao primario" disabled={salvando}>
            Salvar
          </button>
        </>
      }
    >
      <form
        id="form-salvar-planejamento"
        className="formulario"
        onSubmit={(e) => {
          e.preventDefault()
          void enviar()
        }}
      >
        <label className={erro ? 'campo com-erro' : 'campo'}>
          <span>Nome</span>
          <input
            value={nome}
            maxLength={100}
            autoFocus
            aria-invalid={erro != null}
            onChange={(e) => setNome(e.target.value)}
          />
          {erro && <small className="erro-campo">{erro}</small>}
        </label>
      </form>
    </Dialogo>
  )
}
