import { useEffect, useState, type FormEvent } from 'react'
import { api, ErroApi } from '../../api'
import type { Coordenador, Curso } from '../../tipos'
import { Busca, Dica, juntarNomes, mensagemDe, Nota, RODAPE, useCursos } from './comum'

/** HU01: Admin · Cursos. */
export function AdminCursos() {
  const { cursos, erro: erroLista, recarregar } = useCursos()
  const [coordenadores, setCoordenadores] = useState<Record<number, Coordenador[]>>({})
  const [editando, setEditando] = useState<Curso | null>(null)
  const [codigo, setCodigo] = useState('')
  const [nome, setNome] = useState('')
  const [enviando, setEnviando] = useState(false)
  const [erro, setErro] = useState<ErroApi | null>(null)
  const [sucesso, setSucesso] = useState<string | null>(null)
  const [removendo, setRemovendo] = useState<number | null>(null)
  const [busca, setBusca] = useState('')

  useEffect(() => {
    if (!cursos) return
    Promise.all(cursos.map((c) => api.coordenadores(c.id).then((lista) => [c.id, lista] as const)))
      .then((pares) => setCoordenadores(Object.fromEntries(pares)))
      .catch(() => setCoordenadores({}))
  }, [cursos])

  if (erroLista) {
    return (
      <main className="pagina">
        <p className="alerta erro" role="alert">
          {erroLista}
        </p>
      </main>
    )
  }

  const codigoLimpo = codigo.trim()
  const codigoEmUso = !!cursos?.some((c) => c.codigo === codigoLimpo && c.id !== editando?.id)

  function limpar() {
    setEditando(null)
    setCodigo('')
    setNome('')
    setErro(null)
  }

  function editar(curso: Curso) {
    setEditando(curso)
    setCodigo(curso.codigo)
    setNome(curso.nome)
    setErro(null)
    setSucesso(null)
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  async function salvar(e: FormEvent) {
    e.preventDefault()
    setEnviando(true)
    setErro(null)
    setSucesso(null)
    try {
      const dados = { codigo: codigoLimpo, nome: nome.trim() }
      const salvo = editando ? await api.atualizarCurso(editando.id, dados) : await api.criarCurso(dados)
      setSucesso(editando ? `Curso ${salvo.codigo} atualizado.` : `Curso ${salvo.codigo} cadastrado.`)
      limpar()
      await recarregar()
    } catch (e) {
      setErro(e instanceof ErroApi ? e : new ErroApi(0, 'Erro ao salvar o curso'))
    } finally {
      setEnviando(false)
    }
  }

  async function remover(curso: Curso) {
    setErro(null)
    setSucesso(null)
    try {
      await api.removerCurso(curso.id)
      setRemovendo(null)
      if (editando?.id === curso.id) limpar()
      setSucesso(`Curso ${curso.codigo} removido.`)
      await recarregar()
    } catch (e) {
      setRemovendo(null)
      setErro(new ErroApi(0, mensagemDe(e, 'Erro ao remover o curso')))
    }
  }

  const termo = busca.trim().toLowerCase()
  const visiveis = (cursos ?? []).filter(
    (c) => !termo || c.codigo.toLowerCase().includes(termo) || c.nome.toLowerCase().includes(termo),
  )

  return (
    <main className="pagina admin">
      <p className="sobretitulo">Administração institucional</p>
      <h1>Cursos</h1>
      <p className="texto-apoio">
        Cadastre os cursos da instituição. Cada curso tem os próprios coordenadores, fluxos e períodos de matrícula.
      </p>

      <form className="admin-cartao" onSubmit={salvar}>
        <div className="admin-cartao-topo">
          <h2>{editando ? `Editar curso ${editando.codigo}` : 'Cadastrar curso'}</h2>
          <span className="selo mini">• {editando ? 'Edição' : 'Novo curso'}</span>
        </div>
        <div className="admin-campos">
          <label className={erro?.doCampo('codigo') ? 'campo com-erro' : 'campo'}>
            <span>Código</span>
            <input value={codigo} onChange={(e) => setCodigo(e.target.value)} maxLength={20} required />
            {erro?.doCampo('codigo') && <small className="erro-campo">{erro.doCampo('codigo')}</small>}
          </label>
          <label className="campo">
            <span>Nome do curso</span>
            <input value={nome} onChange={(e) => setNome(e.target.value)} maxLength={255} required />
          </label>
        </div>
        <div className="admin-cartao-rodape">
          {codigoLimpo &&
            (codigoEmUso ? (
              <Dica ok={false}>Código já usado por outro curso.</Dica>
            ) : (
              <Dica ok>
                Código ainda não usado por outro curso.
                {!editando && (
                  <>
                    {' '}
                    Depois de cadastrar, vincule os coordenadores em <a href="#/coordenadores">Coordenadores</a>.
                  </>
                )}
              </Dica>
            ))}
          <div className="admin-botoes">
            {editando && (
              <button type="button" className="botao discreto" onClick={limpar}>
                Cancelar
              </button>
            )}
            <button className="botao primario" disabled={enviando || codigoEmUso}>
              {enviando ? 'Salvando…' : editando ? 'Salvar curso' : 'Cadastrar curso'}
            </button>
          </div>
        </div>
      </form>

      {erro && !erro.doCampo('codigo') && (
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
          <h2>Cursos cadastrados</h2>
          <small>
            {cursos?.length ?? 0} {cursos?.length === 1 ? 'curso cadastrado' : 'cursos cadastrados'}
          </small>
        </div>
        <Busca valor={busca} aoMudar={setBusca} rotulo="Buscar por código ou nome" />
      </div>

      {!cursos ? (
        <p className="carregando">Carregando…</p>
      ) : (
        <div className="admin-tabela">
          <div className="admin-linha cabecalho">
            <span>Curso</span>
            <span>Coordenadores</span>
            <span>Ações</span>
          </div>
          {visiveis.map((c) => {
            const lista = coordenadores[c.id] ?? []
            return (
              <div className="admin-linha" key={c.id}>
                <span>
                  <code>{c.codigo}</code>
                  <strong>{c.nome}</strong>
                </span>
                <span>
                  <a href={`#/coordenadores?curso=${c.id}`}>
                    <code>
                      {lista.length} {lista.length === 1 ? 'coordenador' : 'coordenadores'}
                    </code>
                  </a>
                  <span>{lista.length ? juntarNomes(lista.map((x) => x.nome)) : 'Nenhum coordenador'}</span>
                </span>
                <span className="admin-acoes">
                  {removendo === c.id ? (
                    <>
                      <button type="button" className="botao-link perigo" onClick={() => remover(c)}>
                        Confirmar remoção
                      </button>
                      <button type="button" className="botao-link" onClick={() => setRemovendo(null)}>
                        Cancelar
                      </button>
                    </>
                  ) : (
                    <>
                      <a className="botao-link" href={`#/painel?curso=${c.id}`}>
                        Coordenação
                      </a>
                      <button type="button" className="botao-link" onClick={() => editar(c)}>
                        Editar
                      </button>
                      <button type="button" className="botao-link perigo" onClick={() => setRemovendo(c.id)}>
                        Remover
                      </button>
                    </>
                  )}
                </span>
              </div>
            )
          })}
          <div className="admin-linha rodape">
            <span>
              Exibindo {visiveis.length} de {cursos.length} {cursos.length === 1 ? 'curso' : 'cursos'}
            </span>
          </div>
        </div>
      )}

      <Nota>
        Os coordenadores de cada curso são cadastrados em <a href="#/coordenadores">Coordenadores</a>, e os períodos
        de matrícula, em <a href="#/periodos">Períodos</a>.
      </Nota>
      <p className="admin-rodape">{RODAPE}</p>
    </main>
  )
}
