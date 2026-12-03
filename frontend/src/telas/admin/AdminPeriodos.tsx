import { useEffect, useState, type FormEvent } from 'react'
import { api, ErroApi } from '../../api'
import type { PeriodoMatricula } from '../../tipos'
import {
  Busca,
  Dica,
  formatarIntervalo,
  hojeIso,
  mensagemDe,
  Nota,
  RODAPE,
  useCursoEscolhido,
  useCursos,
} from './comum'

const FORMATO_SEMESTRE = /^\d{4}\.[12]$/

/** Situação mostrada na lista. Aberto e encerrado vêm do Figma; antes do início, "Agendado". */
function situacao(p: PeriodoMatricula, hoje: string) {
  if (p.aberto) return { rotulo: 'Aberto', texto: 'Oferta visível aos alunos', classe: 'aberto' }
  if (p.dataInicio > hoje) return { rotulo: 'Agendado', texto: 'Oferta oculta aos alunos', classe: 'agendado' }
  return { rotulo: 'Encerrado', texto: 'Oferta oculta aos alunos', classe: 'encerrado' }
}

/** HU02: Admin · Períodos de matrícula. */
export function AdminPeriodos() {
  const { cursos, erro: erroCursos } = useCursos()
  const { curso, escolher } = useCursoEscolhido(cursos, 'periodos')
  const [periodos, setPeriodos] = useState<PeriodoMatricula[] | null>(null)
  const [erroLista, setErroLista] = useState<string | null>(null)
  const [editando, setEditando] = useState<PeriodoMatricula | null>(null)
  const [semestre, setSemestre] = useState('')
  const [inicio, setInicio] = useState('')
  const [fim, setFim] = useState('')
  const [enviando, setEnviando] = useState(false)
  const [erro, setErro] = useState<ErroApi | null>(null)
  const [sucesso, setSucesso] = useState<string | null>(null)
  const [removendo, setRemovendo] = useState<number | null>(null)
  const [busca, setBusca] = useState('')

  const cursoId = curso?.id
  useEffect(() => {
    if (cursoId == null) return
    setPeriodos(null)
    setEditando(null)
    api
      .periodos(cursoId)
      .then(setPeriodos)
      .catch((e) => setErroLista(mensagemDe(e, 'Erro ao carregar os períodos')))
  }, [cursoId])

  const falha = erroCursos ?? erroLista
  if (falha) {
    return (
      <main className="pagina">
        <p className="alerta erro" role="alert">
          {falha}
        </p>
      </main>
    )
  }
  if (!cursos) return <main className="pagina"><p className="carregando">Carregando…</p></main>
  if (!curso) {
    return (
      <main className="pagina admin">
        <h1>Períodos de matrícula</h1>
        <p className="texto-apoio">
          Nenhum curso cadastrado. <a href="#/cursos">Cadastre um curso</a> antes dos períodos.
        </p>
      </main>
    )
  }

  // Mesmas regras do back (HU02), para avisar antes de salvar
  const outros = (periodos ?? []).filter((p) => p.id !== editando?.id)
  const semestreLimpo = semestre.trim()
  const formatoOk = FORMATO_SEMESTRE.test(semestreLimpo)
  const datasOk = !!inicio && !!fim && fim >= inicio
  const repetido = outros.find((p) => p.semestreLetivo === semestreLimpo)
  const sobreposto = datasOk ? outros.find((p) => p.dataInicio <= fim && p.dataFim >= inicio) : undefined
  const preenchido = !!semestreLimpo && !!inicio && !!fim

  let dica: { ok: boolean; texto: string } | null = null
  if (preenchido) {
    if (!formatoOk) dica = { ok: false, texto: 'Use o formato AAAA.S, por exemplo 2027.1.' }
    else if (!datasOk) dica = { ok: false, texto: 'A data de fim não pode ser antes da data de início.' }
    else if (repetido) dica = { ok: false, texto: `Já existe um período para ${semestreLimpo} neste curso.` }
    else if (sobreposto) dica = { ok: false, texto: `As datas se sobrepõem ao período de ${sobreposto.semestreLetivo}.` }
    else dica = { ok: true, texto: 'Sem sobreposição com outros períodos do curso e semestre letivo ainda não usado.' }
  }

  function limpar() {
    setEditando(null)
    setSemestre('')
    setInicio('')
    setFim('')
    setErro(null)
  }

  function editar(p: PeriodoMatricula) {
    setEditando(p)
    setSemestre(p.semestreLetivo)
    setInicio(p.dataInicio)
    setFim(p.dataFim)
    setErro(null)
    setSucesso(null)
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  async function recarregar(id: number) {
    setPeriodos(await api.periodos(id))
  }

  async function salvar(e: FormEvent) {
    e.preventDefault()
    if (!curso) return
    setEnviando(true)
    setErro(null)
    setSucesso(null)
    try {
      const dados = { semestreLetivo: semestreLimpo, dataInicio: inicio, dataFim: fim }
      const salvo = editando ? await api.atualizarPeriodo(editando.id, dados) : await api.criarPeriodo(curso.id, dados)
      setSucesso(`Período de ${salvo.semestreLetivo} ${editando ? 'atualizado' : 'salvo'}.`)
      limpar()
      await recarregar(curso.id)
    } catch (e) {
      setErro(e instanceof ErroApi ? e : new ErroApi(0, 'Erro ao salvar o período'))
    } finally {
      setEnviando(false)
    }
  }

  async function remover(p: PeriodoMatricula) {
    if (!curso) return
    setErro(null)
    setSucesso(null)
    try {
      await api.removerPeriodo(p.id)
      setRemovendo(null)
      if (editando?.id === p.id) limpar()
      setSucesso(`Período de ${p.semestreLetivo} removido.`)
      await recarregar(curso.id)
    } catch (e) {
      setRemovendo(null)
      setErro(new ErroApi(0, mensagemDe(e, 'Erro ao remover o período')))
    }
  }

  const hoje = hojeIso()
  const termo = busca.trim()
  const visiveis = (periodos ?? []).filter((p) => !termo || p.semestreLetivo.includes(termo))

  return (
    <main className="pagina admin">
      <p className="sobretitulo">{curso.nome}</p>
      <h1>Períodos de matrícula</h1>
      <p className="texto-apoio">Defina quando a oferta de cada semestre letivo fica visível para os alunos do curso.</p>

      <form className="admin-cartao" onSubmit={salvar}>
        <div className="admin-cartao-topo">
          <h2>{editando ? `Editar período de ${editando.semestreLetivo}` : 'Novo período'}</h2>
          <span className="selo mini">• {editando ? 'Edição' : 'Novo'}</span>
        </div>
        <div className="admin-campos">
          <label className="campo">
            <span>Curso</span>
            <select value={curso.id} onChange={(e) => escolher(Number(e.target.value))} disabled={!!editando}>
              {cursos.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.codigo} · {c.nome}
                </option>
              ))}
            </select>
          </label>
          <label className={erro?.doCampo('dataInicio') ? 'campo com-erro' : 'campo'}>
            <span>Data de início</span>
            <input type="date" value={inicio} onChange={(e) => setInicio(e.target.value)} required />
          </label>
          <label className={erro?.doCampo('semestreLetivo') ? 'campo com-erro' : 'campo'}>
            <span>Semestre letivo</span>
            <input value={semestre} onChange={(e) => setSemestre(e.target.value)} placeholder="2027.1" required />
            <small>Ano e semestre, no formato AAAA.S</small>
          </label>
          <label className={erro?.doCampo('dataFim') ? 'campo com-erro' : 'campo'}>
            <span>Data de fim</span>
            <input type="date" value={fim} onChange={(e) => setFim(e.target.value)} required />
            <small>O último dia também faz parte do período</small>
          </label>
        </div>
        <div className="admin-cartao-rodape">
          {dica && <Dica ok={dica.ok}>{dica.texto}</Dica>}
          <div className="admin-botoes">
            {editando && (
              <button type="button" className="botao discreto" onClick={limpar}>
                Cancelar
              </button>
            )}
            <button className="botao primario" disabled={enviando || (dica != null && !dica.ok)}>
              {enviando ? 'Salvando…' : 'Salvar período'}
            </button>
          </div>
        </div>
      </form>

      {erro && (
        <p className="alerta erro" role="alert">
          {erro.message}
        </p>
      )}
      {sucesso && (
        <p className="alerta sucesso" role="status">
          {sucesso}
        </p>
      )}

      <div className="admin-lista-topo">
        <div>
          <h2>Períodos cadastrados</h2>
          <small>
            {periodos?.length ?? 0} {periodos?.length === 1 ? 'período' : 'períodos'} de {curso.nome}
          </small>
        </div>
        <Busca valor={busca} aoMudar={setBusca} rotulo="Buscar por semestre letivo" />
      </div>

      {!periodos ? (
        <p className="carregando">Carregando…</p>
      ) : (
        <div className="admin-tabela">
          <div className="admin-linha cabecalho">
            <span>Semestre letivo · Datas</span>
            <span>Situação</span>
            <span>Ações</span>
          </div>
          {visiveis.map((p) => {
            const s = situacao(p, hoje)
            return (
              <div className="admin-linha" key={p.id}>
                <span>
                  <code>{p.semestreLetivo}</code>
                  <strong>{formatarIntervalo(p.dataInicio, p.dataFim)}</strong>
                </span>
                <span>
                  <code className={`situacao-${s.classe}`}>{s.rotulo}</code>
                  <span>{s.texto}</span>
                </span>
                <span className="admin-acoes">
                  {removendo === p.id ? (
                    <>
                      <button type="button" className="botao-link perigo" onClick={() => remover(p)}>
                        Confirmar remoção
                      </button>
                      <button type="button" className="botao-link" onClick={() => setRemovendo(null)}>
                        Cancelar
                      </button>
                    </>
                  ) : (
                    <>
                      <button type="button" className="botao-link" onClick={() => editar(p)}>
                        Editar
                      </button>
                      <button type="button" className="botao-link perigo" onClick={() => setRemovendo(p.id)}>
                        Remover
                      </button>
                    </>
                  )}
                </span>
              </div>
            )
          })}
          {periodos.length === 0 && (
            <div className="admin-linha vazia">
              <span>Nenhum período cadastrado para este curso.</span>
            </div>
          )}
          <div className="admin-linha rodape">
            <span>
              Exibindo {visiveis.length} de {periodos.length} {periodos.length === 1 ? 'período' : 'períodos'}
            </span>
          </div>
        </div>
      )}

      <Nota>
        Fora das datas do período, horários e professores ficam ocultos para os alunos. O admin pode corrigir ou
        remover um período.
      </Nota>
      <p className="admin-rodape">{RODAPE}</p>
    </main>
  )
}
