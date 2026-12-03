import { useEffect, useState, type FormEvent } from 'react'
import { api, ErroApi } from '../../api'
import type { Coordenador } from '../../tipos'
import { Busca, Dica, mensagemDe, Nota, RODAPE, useCursoEscolhido, useCursos } from './comum'

/** HU01: Admin · Coordenadores do curso. */
export function AdminCoordenadores() {
  const { cursos, erro: erroCursos } = useCursos()
  const { curso, escolher } = useCursoEscolhido(cursos, 'coordenadores')
  const [coordenadores, setCoordenadores] = useState<Coordenador[] | null>(null)
  const [erroLista, setErroLista] = useState<string | null>(null)
  const [nome, setNome] = useState('')
  const [email, setEmail] = useState('')
  const [senha, setSenha] = useState('')
  const [enviando, setEnviando] = useState(false)
  const [erro, setErro] = useState<ErroApi | null>(null)
  const [sucesso, setSucesso] = useState<string | null>(null)
  const [busca, setBusca] = useState('')

  const cursoId = curso?.id
  useEffect(() => {
    if (cursoId == null) return
    setCoordenadores(null)
    api
      .coordenadores(cursoId)
      .then(setCoordenadores)
      .catch((e) => setErroLista(mensagemDe(e, 'Erro ao carregar os coordenadores')))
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
        <h1>Coordenadores do curso</h1>
        <p className="texto-apoio">
          Nenhum curso cadastrado. <a href="#/cursos">Cadastre um curso</a> antes dos coordenadores.
        </p>
      </main>
    )
  }

  async function cadastrar(e: FormEvent) {
    e.preventDefault()
    if (!curso) return
    setEnviando(true)
    setErro(null)
    setSucesso(null)
    try {
      const novo = await api.cadastrarCoordenador(curso.id, { nome: nome.trim(), email: email.trim(), senha })
      setSucesso(`${novo.nome} cadastrado como coordenador de ${curso.nome}.`)
      setNome('')
      setEmail('')
      setSenha('')
      setCoordenadores(await api.coordenadores(curso.id))
    } catch (e) {
      setErro(e instanceof ErroApi ? e : new ErroApi(0, 'Erro ao cadastrar o coordenador'))
    } finally {
      setEnviando(false)
    }
  }

  const termo = busca.trim().toLowerCase()
  const visiveis = (coordenadores ?? []).filter(
    (c) => !termo || c.nome.toLowerCase().includes(termo) || c.email.toLowerCase().includes(termo),
  )
  const erroDe = (campo: string) => erro?.doCampo(campo)
  const erroGeral = erro && !erro.detalhes.some((d) => d.campo && ['nome', 'email', 'senha'].includes(d.campo))

  return (
    <main className="pagina admin">
      <p className="sobretitulo">{curso.nome}</p>
      <h1>Coordenadores do curso</h1>
      <p className="texto-apoio">
        Cadastre quem coordena cada curso. O coordenador só altera fluxos, equivalências e ofertas do próprio curso.
      </p>

      <form className="admin-cartao" onSubmit={cadastrar}>
        <div className="admin-cartao-topo">
          <h2>Cadastrar coordenador</h2>
          <span className="selo mini">• Novo acesso</span>
        </div>
        <div className="admin-campos">
          <label className="campo">
            <span>Curso</span>
            <select value={curso.id} onChange={(e) => escolher(Number(e.target.value))}>
              {cursos.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.codigo} · {c.nome}
                </option>
              ))}
            </select>
          </label>
          <label className={erroDe('email') ? 'campo com-erro' : 'campo'}>
            <span>E-mail</span>
            <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required />
            {erroDe('email') && <small className="erro-campo">{erroDe('email')}</small>}
          </label>
          <label className={erroDe('nome') ? 'campo com-erro' : 'campo'}>
            <span>Nome completo</span>
            <input value={nome} onChange={(e) => setNome(e.target.value)} maxLength={255} required />
            <small className={erroDe('nome') ? 'erro-campo' : undefined}>
              {erroDe('nome') ?? 'Nome exibido na área de gestão'}
            </small>
          </label>
          <label className={erroDe('senha') ? 'campo com-erro' : 'campo'}>
            <span>Senha inicial</span>
            <input
              type="password"
              value={senha}
              onChange={(e) => setSenha(e.target.value)}
              minLength={8}
              maxLength={100}
              autoComplete="new-password"
              required
            />
            <small className={erroDe('senha') ? 'erro-campo' : undefined}>
              {erroDe('senha') ?? 'Mínimo de 8 caracteres'}
            </small>
          </label>
        </div>
        <div className="admin-cartao-rodape">
          <Dica ok>O acesso fica restrito ao curso {curso.nome}.</Dica>
          <div className="admin-botoes">
            <button className="botao primario" disabled={enviando}>
              {enviando ? 'Cadastrando…' : 'Cadastrar coordenador'}
            </button>
          </div>
        </div>
      </form>

      {erro && erroGeral && (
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
          <h2>Coordenadores de {curso.nome}</h2>
          <small>
            {coordenadores?.length ?? 0}{' '}
            {coordenadores?.length === 1 ? 'coordenador vinculado' : 'coordenadores vinculados'}
          </small>
        </div>
        <Busca valor={busca} aoMudar={setBusca} rotulo="Buscar por nome ou e-mail" />
      </div>

      {!coordenadores ? (
        <p className="carregando">Carregando…</p>
      ) : (
        <div className="admin-tabela">
          <div className="admin-linha cabecalho duas">
            <span>Coordenador</span>
            <span>Curso</span>
          </div>
          {visiveis.map((c) => (
            <div className="admin-linha duas" key={c.id}>
              <span>
                <code>{c.nome}</code>
                <span>{c.email}</span>
              </span>
              <span>
                <code>{curso.nome}</code>
              </span>
            </div>
          ))}
          {coordenadores.length === 0 && (
            <div className="admin-linha vazia">
              <span>Nenhum coordenador vinculado a este curso.</span>
            </div>
          )}
          <div className="admin-linha rodape">
            <span>
              Exibindo {visiveis.length} de {coordenadores.length}{' '}
              {coordenadores.length === 1 ? 'coordenador' : 'coordenadores'}
            </span>
          </div>
        </div>
      )}

      <Nota>Cada coordenador fica vinculado a um único curso; um curso pode ter mais de um coordenador.</Nota>
      <p className="admin-rodape">{RODAPE}</p>
    </main>
  )
}
