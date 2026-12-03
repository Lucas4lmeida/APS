import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { api, ErroApi } from '../../api'
import { Icone } from '../../componentes/Icone'
import type { Disciplina, Equivalencia, FluxoDetalhe, FluxoResumo, PaginaEquivalencias, Usuario } from '../../tipos'
import { mensagemDe } from '../admin/comum'
import { CabecalhoCoordenacao, RodapeCoordenacao, useCursoEFluxos } from './comum'

const POR_PAGINA = 5

/** "2015.1 · Matriz 2015.1", como no seletor de fluxo do Figma. */
function rotuloFluxo(f: FluxoResumo) {
  return `${f.vigenciaInicio} · Matriz ${f.nome}${f.rotulo === 'RASCUNHO' ? ' (rascunho)' : ''}`
}

/** Obrigatórias por semestre e o catálogo de optativas; pré-requisitos externos não entram em equivalência. */
function grupos(fluxo: FluxoDetalhe | undefined) {
  if (!fluxo) return []
  const lista = fluxo.semestres
    .filter((s) => s.disciplinas.length > 0)
    .map((s) => ({ rotulo: `${s.numero}º semestre`, disciplinas: s.disciplinas }))
  if (fluxo.optativas.length) lista.push({ rotulo: 'Optativas', disciplinas: fluxo.optativas })
  return lista
}

function descricao(d: Disciplina | undefined) {
  if (!d) return ' '
  const creditos = `${d.creditos} ${d.creditos === 1 ? 'crédito' : 'créditos'}`
  return d.tipo === 'OPTATIVA'
    ? `${creditos} · catálogo de optativas · optativa`
    : `${creditos} · ${d.semestre}º semestre · obrigatória`
}

/**
 * Fluxos sugeridos: B é o vigente e A, a matriz anterior mais recente (o caso comum: da matriz
 * antiga para a atual). Sem matriz anterior, A é qualquer outro fluxo.
 */
function fluxosIniciais(fluxos: FluxoResumo[]) {
  const b = fluxos.find((f) => f.rotulo === 'VIGENTE') ?? fluxos[0]
  const outros = fluxos.filter((f) => f.id !== b?.id).sort((x, y) => y.vigenciaInicio.localeCompare(x.vigenciaInicio))
  const a = outros.find((f) => b && f.vigenciaInicio < b.vigenciaInicio) ?? outros[0]
  return { a: a?.id ?? null, b: b?.id ?? null }
}

/** HU04: Cadastrar equivalência (Figma "Cadastrar equivalência"). */
export function Equivalencias({ usuario }: { usuario: Usuario }) {
  const { curso, fluxos, erro: erroCarga } = useCursoEFluxos(usuario.cursoId)
  const [fluxoA, setFluxoA] = useState<number | null>(null)
  const [fluxoB, setFluxoB] = useState<number | null>(null)
  const [detalhes, setDetalhes] = useState<Record<number, FluxoDetalhe>>({})
  const [disciplinaA, setDisciplinaA] = useState<number | null>(null)
  const [disciplinaB, setDisciplinaB] = useState<number | null>(null)
  const [paresDeA, setParesDeA] = useState<Equivalencia[]>([])
  const [editando, setEditando] = useState<Equivalencia | null>(null)
  const [enviando, setEnviando] = useState(false)
  const [erro, setErro] = useState<string | null>(null)
  const [sucesso, setSucesso] = useState<string | null>(null)

  const [busca, setBusca] = useState('')
  const [buscaAplicada, setBuscaAplicada] = useState('')
  const [pagina, setPagina] = useState(0)
  const [lista, setLista] = useState<PaginaEquivalencias | null>(null)
  const [erroLista, setErroLista] = useState<string | null>(null)
  const [versao, setVersao] = useState(0)
  const [removendo, setRemovendo] = useState<string | null>(null)

  useEffect(() => {
    if (!fluxos) return
    const { a, b } = fluxosIniciais(fluxos)
    setFluxoA(a)
    setFluxoB(b)
  }, [fluxos])

  // Disciplinas de cada fluxo escolhido (guardadas para não buscar de novo ao trocar)
  useEffect(() => {
    for (const id of [fluxoA, fluxoB]) {
      if (id && !detalhes[id]) {
        api
          .fluxo(id)
          .then((f) => setDetalhes((atual) => ({ ...atual, [id]: f })))
          .catch((e) => setErro(mensagemDe(e, 'Erro ao carregar as disciplinas do fluxo')))
      }
    }
  }, [fluxoA, fluxoB, detalhes])

  // Pares já cadastrados da disciplina A, para avisar antes de enviar
  useEffect(() => {
    if (!disciplinaA) {
      setParesDeA([])
      return
    }
    api
      .equivalenciasDa(disciplinaA)
      .then(setParesDeA)
      .catch(() => setParesDeA([]))
  }, [disciplinaA, versao])

  // A busca espera a pessoa parar de digitar
  useEffect(() => {
    const espera = setTimeout(() => {
      setBuscaAplicada(busca.trim())
      setPagina(0)
    }, 250)
    return () => clearTimeout(espera)
  }, [busca])

  useEffect(() => {
    if (!fluxoA || !fluxoB || fluxoA === fluxoB) {
      setLista(null)
      return
    }
    setErroLista(null)
    api
      .equivalenciasEntre(fluxoA, fluxoB, buscaAplicada, pagina, POR_PAGINA)
      .then(setLista)
      .catch((e) => setErroLista(mensagemDe(e, 'Erro ao carregar as equivalências')))
  }, [fluxoA, fluxoB, buscaAplicada, pagina, versao])

  const resumoA = fluxos?.find((f) => f.id === fluxoA)
  const resumoB = fluxos?.find((f) => f.id === fluxoB)
  const todasA = useMemo(() => grupos(detalhes[fluxoA ?? -1]), [detalhes, fluxoA])
  const todasB = useMemo(() => grupos(detalhes[fluxoB ?? -1]), [detalhes, fluxoB])
  const escolhidaA = todasA.flatMap((g) => g.disciplinas).find((d) => d.id === disciplinaA)
  const escolhidaB = todasB.flatMap((g) => g.disciplinas).find((d) => d.id === disciplinaB)

  const parJaCadastrado = paresDeA.some(
    (p) =>
      p.equivalente.id === disciplinaB &&
      !(editando && editando.disciplina.id === disciplinaA && editando.equivalente.id === disciplinaB),
  )
  const situacao = situacaoDoPar()
  const podeRegistrar = situacao.tipo !== 'bloqueio' && !!escolhidaA && !!escolhidaB && !enviando

  function situacaoDoPar(): { tipo: 'ok' | 'atencao' | 'bloqueio'; texto: string } {
    if (!fluxoA || !fluxoB) return { tipo: 'bloqueio', texto: 'Escolha os dois fluxos.' }
    if (fluxoA === fluxoB) return { tipo: 'bloqueio', texto: 'Escolha dois fluxos diferentes: a equivalência liga matrizes distintas.' }
    if (!escolhidaA || !escolhidaB) return { tipo: 'bloqueio', texto: 'Escolha uma disciplina em cada fluxo.' }
    if (parJaCadastrado) return { tipo: 'bloqueio', texto: 'Esse par já está cadastrado.' }
    if (escolhidaA.creditos !== escolhidaB.creditos) {
      return {
        tipo: 'atencao',
        texto: `Par ainda não cadastrado. As disciplinas pertencem a fluxos diferentes, mas os créditos são diferentes (${escolhidaA.creditos} e ${escolhidaB.creditos}): confira o conteúdo antes de registrar.`,
      }
    }
    return {
      tipo: 'ok',
      texto: 'Par ainda não cadastrado. As disciplinas pertencem a fluxos diferentes e possuem a mesma carga de créditos.',
    }
  }

  function trocarFluxo(lado: 'A' | 'B', id: number) {
    if (lado === 'A') {
      setFluxoA(id)
      setDisciplinaA(null)
    } else {
      setFluxoB(id)
      setDisciplinaB(null)
    }
    setEditando(null)
    setPagina(0)
  }

  function inverter() {
    setFluxoA(fluxoB)
    setFluxoB(fluxoA)
    setDisciplinaA(disciplinaB)
    setDisciplinaB(disciplinaA)
    setPagina(0)
  }

  function editar(item: Equivalencia) {
    setEditando(item)
    setDisciplinaA(item.disciplina.id)
    setDisciplinaB(item.equivalente.id)
    setErro(null)
    setSucesso(null)
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  function cancelarEdicao() {
    setEditando(null)
    setDisciplinaA(null)
    setDisciplinaB(null)
  }

  async function registrar(e: FormEvent) {
    e.preventDefault()
    if (!podeRegistrar || !escolhidaA || !escolhidaB) return
    setEnviando(true)
    setErro(null)
    setSucesso(null)
    try {
      if (editando) {
        await api.alterarEquivalencia(editando.disciplina.id, editando.equivalente.id, {
          disciplinaId: escolhidaA.id,
          equivalenteId: escolhidaB.id,
        })
      } else {
        await api.cadastrarEquivalencia(escolhidaA.id, escolhidaB.id)
      }
      setSucesso(
        `${escolhidaA.codigo} · ${escolhidaA.nome} agora equivale a ${escolhidaB.codigo} · ${escolhidaB.nome}.`,
      )
      setEditando(null)
      setDisciplinaA(null)
      setDisciplinaB(null)
      setVersao((v) => v + 1)
    } catch (falha) {
      setErro(falha instanceof ErroApi ? falha.message : 'Não foi possível registrar a equivalência')
    } finally {
      setEnviando(false)
    }
  }

  async function remover(item: Equivalencia) {
    setErro(null)
    setSucesso(null)
    try {
      await api.removerEquivalencia(item.disciplina.id, item.equivalente.id)
      setSucesso(`Equivalência entre ${item.disciplina.codigo} e ${item.equivalente.codigo} removida.`)
      if (editando?.disciplina.id === item.disciplina.id && editando.equivalente.id === item.equivalente.id) {
        cancelarEdicao()
      }
      // Se a página ficou vazia, volta uma
      if (lista && lista.itens.length === 1 && pagina > 0) setPagina(pagina - 1)
      setVersao((v) => v + 1)
    } catch (falha) {
      setErro(mensagemDe(falha, 'Não foi possível remover a equivalência'))
    } finally {
      setRemovendo(null)
    }
  }

  const poucosFluxos = fluxos !== null && fluxos.length < 2

  return (
    <main className="pagina coord">
      <CabecalhoCoordenacao
        curso={curso}
        titulo="Cadastrar equivalência"
        texto="Reconheça o mesmo aprendizado entre fluxos e dê continuidade ao percurso dos alunos."
        voltar={{ href: '#/painel', rotulo: 'Painel do coordenador' }}
      />

      {erroCarga && (
        <p className="alerta erro" role="alert">
          {erroCarga}
        </p>
      )}
      {poucosFluxos && (
        <div className="coord-vazio">
          <p>A equivalência liga disciplinas de dois fluxos. Cadastre outro fluxo do curso para começar.</p>
          <a className="botao primario" href="#/fluxos">
            Cadastrar fluxo
          </a>
        </div>
      )}

      {fluxos && !poucosFluxos && (
        <>
          <form className="coord-cartao coord-conectar" onSubmit={registrar}>
            <div className="coord-cartao-topo">
              <h2>Conectar duas disciplinas</h2>
              <span className="selo coord-acesso">{editando ? 'Editando relação' : 'Nova relação'}</span>
            </div>
            <div className="coord-pares">
              <Lado
                lado="A"
                fluxos={fluxos}
                fluxoId={fluxoA}
                aoTrocarFluxo={(id) => trocarFluxo('A', id)}
                grupos={todasA}
                disciplinaId={disciplinaA}
                aoTrocarDisciplina={setDisciplinaA}
                escolhida={escolhidaA}
              />
              <button
                type="button"
                className="coord-inverter"
                onClick={inverter}
                aria-label="Inverter Fluxo A e Fluxo B"
                title="Inverter Fluxo A e Fluxo B"
              >
                <Icone nome="trocar" />
              </button>
              <Lado
                lado="B"
                fluxos={fluxos}
                fluxoId={fluxoB}
                aoTrocarFluxo={(id) => trocarFluxo('B', id)}
                grupos={todasB}
                disciplinaId={disciplinaB}
                aoTrocarDisciplina={setDisciplinaB}
                escolhida={escolhidaB}
              />
            </div>
            <div className="coord-conectar-rodape">
              <p className={`coord-situacao ${situacao.tipo}`} role="status">
                <Icone nome={situacao.tipo === 'ok' ? 'ok' : situacao.tipo === 'atencao' ? 'alerta' : 'info'} />
                {situacao.texto}
              </p>
              {editando && (
                <button type="button" className="botao secundario" onClick={cancelarEdicao}>
                  Cancelar edição
                </button>
              )}
              <button className="botao primario" type="submit" disabled={!podeRegistrar}>
                {enviando ? 'Salvando…' : editando ? 'Salvar alteração' : 'Registrar equivalência'}
              </button>
            </div>
            {erro && (
              <p className="alerta erro" role="alert">
                {erro}
              </p>
            )}
            {sucesso && (
              <p className="alerta sucesso" role="status">
                {sucesso}
              </p>
            )}
          </form>

          <div className="coord-lista-topo coord-lista-busca">
            <div>
              <h2>Equivalências já cadastradas</h2>
              {resumoA && resumoB && lista && (
                <small>
                  {lista.total} {lista.total === 1 ? 'relação' : 'relações'} entre o fluxo {resumoA.nome} e o fluxo{' '}
                  {resumoB.nome}
                  {buscaAplicada && ` para “${buscaAplicada}”`}
                </small>
              )}
            </div>
            <label className="coord-busca">
              <Icone nome="busca" />
              <input
                type="search"
                value={busca}
                onChange={(e) => setBusca(e.target.value)}
                placeholder="Buscar por código ou disciplina"
                aria-label="Buscar por código ou disciplina"
              />
            </label>
          </div>

          {erroLista && (
            <p className="alerta erro" role="alert">
              {erroLista}
            </p>
          )}
          {fluxoA === fluxoB && <p className="carregando">Escolha dois fluxos diferentes para ver as equivalências.</p>}
          {lista && resumoA && resumoB && (
            <div className="coord-tabela coord-equivalencias" role="table" aria-label="Equivalências cadastradas">
              <div className="coord-tabela-linha cabecalho" role="row">
                <span role="columnheader">Disciplina · Fluxo A {resumoA.nome}</span>
                <span role="columnheader">Equivalente · Fluxo B {resumoB.nome}</span>
                <span role="columnheader">Ações</span>
              </div>
              {lista.itens.length === 0 && (
                <div className="coord-tabela-linha vazia" role="row">
                  <span role="cell">
                    {buscaAplicada
                      ? 'Nenhuma equivalência encontrada para essa busca.'
                      : 'Nenhuma equivalência cadastrada entre esses fluxos ainda.'}
                  </span>
                </div>
              )}
              {lista.itens.map((item) => {
                const chave = `${item.disciplina.id}-${item.equivalente.id}`
                return (
                  <div className="coord-tabela-linha" role="row" key={chave}>
                    <span role="cell" className="coord-ponta">
                      <code>{item.disciplina.codigo}</code>
                      {item.disciplina.nome}
                    </span>
                    <span role="cell" className="coord-ponta">
                      <code>{item.equivalente.codigo}</code>
                      {item.equivalente.nome}
                    </span>
                    <span role="cell" className="coord-acoes-linha">
                      {removendo === chave ? (
                        <>
                          <span>Remover?</span>
                          <button type="button" className="botao-link perigo" onClick={() => remover(item)}>
                            Sim, remover
                          </button>
                          <button type="button" className="botao-link" onClick={() => setRemovendo(null)}>
                            Não
                          </button>
                        </>
                      ) : (
                        <>
                          <button type="button" className="botao-link" onClick={() => editar(item)}>
                            <Icone nome="lapis" tamanho={15} /> Editar
                          </button>
                          <button type="button" className="botao-link perigo" onClick={() => setRemovendo(chave)}>
                            <Icone nome="lixeira" tamanho={15} /> Remover
                          </button>
                        </>
                      )}
                    </span>
                  </div>
                )
              })}
              <div className="coord-tabela-rodape">
                <span>
                  {lista.total === 0
                    ? 'Nenhuma equivalência'
                    : `Exibindo ${lista.pagina * lista.tamanho + 1}–${lista.pagina * lista.tamanho + lista.itens.length} de ${lista.total} ${lista.total === 1 ? 'equivalência' : 'equivalências'} · página ${lista.pagina + 1} de ${lista.totalPaginas}`}
                </span>
                <span className="coord-paginas">
                  <button type="button" className="botao-link" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>
                    <Icone nome="esquerda" tamanho={14} /> Anterior
                  </button>
                  <button
                    type="button"
                    className="botao-link"
                    disabled={pagina >= lista.totalPaginas - 1}
                    onClick={() => setPagina(pagina + 1)}
                  >
                    Próxima <Icone nome="direita" tamanho={14} />
                  </button>
                </span>
              </div>
            </div>
          )}
        </>
      )}

      <p className="coord-nota">
        <Icone nome="info" />A equivalência reconhece a disciplina do Fluxo A no Fluxo B. Revise conteúdo e carga horária
        antes do registro; os códigos podem ser iguais em matrizes diferentes.
      </p>

      <RodapeCoordenacao />
    </main>
  )
}

function Lado({
  lado,
  fluxos,
  fluxoId,
  aoTrocarFluxo,
  grupos,
  disciplinaId,
  aoTrocarDisciplina,
  escolhida,
}: {
  lado: 'A' | 'B'
  fluxos: FluxoResumo[]
  fluxoId: number | null
  aoTrocarFluxo: (id: number) => void
  grupos: { rotulo: string; disciplinas: Disciplina[] }[]
  disciplinaId: number | null
  aoTrocarDisciplina: (id: number | null) => void
  escolhida: Disciplina | undefined
}) {
  return (
    <div className="coord-lado">
      <div className="campo">
        <label htmlFor={`fluxo-${lado}`}>Fluxo {lado}</label>
        <select id={`fluxo-${lado}`} value={fluxoId ?? ''} onChange={(e) => aoTrocarFluxo(Number(e.target.value))}>
          {fluxos.map((f) => (
            <option key={f.id} value={f.id}>
              {rotuloFluxo(f)}
            </option>
          ))}
        </select>
      </div>
      <div className="campo">
        <label htmlFor={`disciplina-${lado}`}>Disciplina do Fluxo {lado}</label>
        <select
          id={`disciplina-${lado}`}
          value={disciplinaId ?? ''}
          onChange={(e) => aoTrocarDisciplina(e.target.value ? Number(e.target.value) : null)}
          disabled={grupos.length === 0}
        >
          <option value="">{grupos.length ? 'Escolha a disciplina' : 'Nenhuma disciplina neste fluxo'}</option>
          {grupos.map((g) => (
            <optgroup key={g.rotulo} label={g.rotulo}>
              {g.disciplinas.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.codigo} · {d.nome}
                </option>
              ))}
            </optgroup>
          ))}
        </select>
        <small>{descricao(escolhida)}</small>
      </div>
    </div>
  )
}
