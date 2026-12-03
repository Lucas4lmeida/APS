import { useCallback, useEffect, useMemo, useState } from 'react'
import { api, ErroApi } from '../api'
import { Dialogo } from '../componentes/Dialogo'
import { hrefDe } from '../navegacao'
import type { PlanejamentoResumo, Usuario } from '../tipos'

type Ordem = 'atualizadoEm' | 'criadoEm' | 'nome'

const ORDENS: { id: Ordem; nome: string }[] = [
  { id: 'atualizadoEm', nome: 'Última edição' },
  { id: 'criadoEm', nome: 'Data de criação' },
  { id: 'nome', nome: 'Nome' },
]

const MESES = ['jan.', 'fev.', 'mar.', 'abr.', 'maio', 'jun.', 'jul.', 'ago.', 'set.', 'out.', 'nov.', 'dez.']

/** "03 out. 2026", como no protótipo. */
function formatarData(iso: string) {
  const data = new Date(iso)
  return `${String(data.getDate()).padStart(2, '0')} ${MESES[data.getMonth()]} ${data.getFullYear()}`
}

/** Planejamento aberto na Simulação (T12) pelo hash: #/simulacao?planejamento=12. */
function hrefAbrir(id: number) {
  return `${hrefDe('simulacao')}?planejamento=${id}`
}

/** Id do planejamento recém-salvo, quando a Simulação volta para cá com #/planejamentos?salvo=12. */
function lerSalvo(): number | null {
  const consulta = window.location.hash.split('?')[1]
  const id = Number(new URLSearchParams(consulta).get('salvo'))
  return Number.isInteger(id) && id > 0 ? id : null
}

/** HU11: lista de planejamentos salvos, com principal, renomear e remover (Figma D9 e estado vazio). */
export function MeusPlanejamentos({ usuario }: { usuario: Usuario }) {
  const [planejamentos, setPlanejamentos] = useState<PlanejamentoResumo[] | null>(null)
  const [curso, setCurso] = useState<string | null>(null)
  const [ordem, setOrdem] = useState<Ordem>('atualizadoEm')
  const [erro, setErro] = useState<string | null>(null)
  const [aviso, setAviso] = useState<string | null>(null)
  const [ocupado, setOcupado] = useState<number | null>(null)
  const [renomeando, setRenomeando] = useState<PlanejamentoResumo | null>(null)
  const [removendo, setRemovendo] = useState<PlanejamentoResumo | null>(null)

  const carregar = useCallback(async () => {
    try {
      const lista = await api.planejamentos(usuario.id)
      setPlanejamentos(lista)
      setErro(null)
      return lista
    } catch (e) {
      setErro(e instanceof ErroApi ? e.message : 'Erro ao carregar os planejamentos')
      return null
    }
  }, [usuario.id])

  useEffect(() => {
    void carregar().then((lista) => {
      // HU11: confirmação de que o planejamento foi armazenado, ao voltar da Simulação.
      const salvo = lerSalvo()
      const nome = lista?.find((p) => p.id === salvo)?.nome
      if (nome) setAviso(`Planejamento “${nome}” salvo.`)
    })
  }, [carregar])

  useEffect(() => {
    // O login do aluno traz o fluxo, não o curso: o curso é o que tem o fluxo do aluno.
    async function buscarCurso() {
      const cursos = await api.cursos()
      if (cursos.length === 1) return cursos[0].nome
      for (const c of cursos) {
        const fluxos = await api.fluxos(c.id)
        if (fluxos.some((f) => f.id === usuario.fluxoId)) return c.nome
      }
      return null
    }
    buscarCurso()
      .then(setCurso)
      .catch(() => setCurso(null))
  }, [usuario.fluxoId])

  const ordenados = useMemo(() => {
    if (!planejamentos) return []
    const comparar = (a: PlanejamentoResumo, b: PlanejamentoResumo) =>
      ordem === 'nome' ? a.nome.localeCompare(b.nome, 'pt-BR') : b[ordem].localeCompare(a[ordem])
    // O principal fica sempre no topo.
    return [...planejamentos].sort((a, b) => Number(b.principal) - Number(a.principal) || comparar(a, b))
  }, [planejamentos, ordem])

  async function definirPrincipal(p: PlanejamentoResumo) {
    setErro(null)
    setAviso(null)
    setOcupado(p.id)
    try {
      await api.atualizarPlanejamento(p.id, { principal: true })
      await carregar()
      setAviso(`“${p.nome}” agora é o seu planejamento principal.`)
    } catch (e) {
      setErro(e instanceof ErroApi ? e.message : 'Não foi possível definir o planejamento principal')
    } finally {
      setOcupado(null)
    }
  }

  async function remover(p: PlanejamentoResumo) {
    setErro(null)
    setAviso(null)
    setOcupado(p.id)
    try {
      await api.removerPlanejamento(p.id)
      setRemovendo(null)
      await carregar()
      setAviso(`Planejamento “${p.nome}” removido.`)
    } catch (e) {
      setRemovendo(null)
      setErro(e instanceof ErroApi ? e.message : 'Não foi possível remover o planejamento')
    } finally {
      setOcupado(null)
    }
  }

  const quantidade = planejamentos?.length ?? 0

  return (
    <main className="pagina planejamentos">
      <div className="cabecalho-pagina">
        <div>
          {curso && <p className="sobretitulo">{curso}</p>}
          <h1>Meus planejamentos</h1>
          <p className="texto-apoio">Guarde possibilidades, compare caminhos e retome de onde parou.</p>
        </div>
        <a className="botao primario" href={hrefDe('simulacao')}>
          + Novo planejamento
        </a>
      </div>

      {erro && (
        <p className="alerta erro" role="alert">
          {erro}
        </p>
      )}
      {aviso && (
        <p className="alerta sucesso" role="status">
          {aviso}
        </p>
      )}

      {!planejamentos && !erro && <p className="carregando">Carregando planejamentos…</p>}

      {planejamentos && (
        <div className="barra-lista">
          <span>
            {quantidade === 0
              ? 'Nenhum planejamento salvo'
              : `${quantidade} ${quantidade === 1 ? 'planejamento salvo' : 'planejamentos salvos'}`}
          </span>
          {quantidade > 1 && (
            <label className="ordenar">
              Ordenar por
              <select value={ordem} onChange={(e) => setOrdem(e.target.value as Ordem)}>
                {ORDENS.map((o) => (
                  <option key={o.id} value={o.id}>
                    {o.nome}
                  </option>
                ))}
              </select>
            </label>
          )}
        </div>
      )}

      {planejamentos && quantidade === 0 && <EstadoVazio />}

      {quantidade > 0 && (
        <>
          <ul className="lista-planejamentos">
            {ordenados.map((p) => (
              <CartaoPlanejamento
                key={p.id}
                planejamento={p}
                outraMatriz={p.fluxoId !== usuario.fluxoId}
                ocupado={ocupado === p.id}
                aoDefinirPrincipal={() => void definirPrincipal(p)}
                aoRenomear={() => setRenomeando(p)}
                aoRemover={() => setRemovendo(p)}
              />
            ))}
          </ul>
          <div className="dica">
            <IconeLampada />
            <p>
              <strong>Há mais de um caminho possível.</strong>
              <br />
              Crie uma alternativa para testar outra carga de disciplinas sem alterar seu plano principal.
            </p>
          </div>
        </>
      )}

      <DialogoRenomear
        planejamento={renomeando}
        aoFechar={() => setRenomeando(null)}
        aoRenomear={async (nome) => {
          await carregar()
          setErro(null)
          setAviso(`Planejamento renomeado para “${nome}”.`)
        }}
      />

      <Dialogo
        titulo="Remover planejamento?"
        aberto={removendo != null}
        aoFechar={() => setRemovendo(null)}
        acoes={
          <>
            <button type="button" className="botao discreto" onClick={() => setRemovendo(null)}>
              Cancelar
            </button>
            <button
              type="button"
              className="botao perigo"
              disabled={ocupado != null}
              onClick={() => removendo && void remover(removendo)}
            >
              Remover
            </button>
          </>
        }
      >
        <p className="texto-apoio">
          “{removendo?.nome}” será apagado. Essa ação não pode ser desfeita.
          {removendo?.principal && ' Ele é o seu principal: a previsão de formatura e a matrícula ficam sem plano padrão até você escolher outro.'}
        </p>
      </Dialogo>

      <p className="rodape-pagina">Seu caminho, com mais clareza. A simulação não substitui a matrícula oficial.</p>
    </main>
  )
}

function CartaoPlanejamento({
  planejamento: p,
  outraMatriz,
  ocupado,
  aoDefinirPrincipal,
  aoRenomear,
  aoRemover,
}: {
  planejamento: PlanejamentoResumo
  /** HU12: montado num fluxo simulado, diferente do atual do aluno. */
  outraMatriz: boolean
  ocupado: boolean
  aoDefinirPrincipal: () => void
  aoRenomear: () => void
  aoRemover: () => void
}) {
  const { totalCreditosExigidos, creditosPendentes } = p.totais
  const creditosNoPlano = totalCreditosExigidos - creditosPendentes
  const semestres = `${p.quantidadeSemestres} ${p.quantidadeSemestres === 1 ? 'semestre' : 'semestres'}`

  return (
    <li className={p.principal ? 'cartao-planejamento principal' : 'cartao-planejamento'}>
      <span className="icone-planejamento" aria-hidden>
        <IconeCaderno />
      </span>

      <div className="planejamento-identificacao">
        <h2>
          {p.nome}
          {p.principal && <span className="selo selo-principal">• Principal</span>}
        </h2>
        <p>
          {p.conclusaoPrevista
            ? `${semestres}, conclusão prevista ${p.conclusaoPrevista}`
            : 'Nenhuma disciplina planejada ainda'}
          {outraMatriz && ` · na matriz ${p.fluxoNome}`}
        </p>
        <small>
          Criado em {formatarData(p.criadoEm)} · Última edição em {formatarData(p.atualizadoEm)}
        </small>
      </div>

      <div className="planejamento-creditos">
        <p>
          <span className="numeros">
            {creditosNoPlano} / {totalCreditosExigidos} cr
          </span>
          <small>
            {p.quantidadeDisciplinas} {p.quantidadeDisciplinas === 1 ? 'disciplina' : 'disciplinas'}
          </small>
        </p>
        {!p.valido ? (
          <span className="selo estado-disponivel" title="Alguma disciplina salva deixou de valer. Abra para revisar.">
            • Precisa de revisão
          </span>
        ) : creditosPendentes > 0 ? (
          <span className="selo estado-disponivel">• {creditosPendentes} créditos pendentes</span>
        ) : (
          <span className="selo estado-cursada">• Planejamento completo</span>
        )}
      </div>

      <div className="planejamento-acoes">
        {!p.principal && (
          <button type="button" className="botao secundario" disabled={ocupado} onClick={aoDefinirPrincipal}>
            Definir como principal
          </button>
        )}
        <button type="button" className="botao secundario" disabled={ocupado} onClick={aoRenomear}>
          Renomear
        </button>
        <button type="button" className="botao secundario perigo-contorno" disabled={ocupado} onClick={aoRemover}>
          Remover
        </button>
        <a className="botao secundario" href={hrefAbrir(p.id)} aria-label={`Abrir ${p.nome}`}>
          Abrir
        </a>
      </div>
    </li>
  )
}

function DialogoRenomear({
  planejamento,
  aoFechar,
  aoRenomear,
}: {
  planejamento: PlanejamentoResumo | null
  aoFechar: () => void
  aoRenomear: (nome: string) => Promise<void>
}) {
  const [nome, setNome] = useState('')
  const [erro, setErro] = useState<string | null>(null)
  const [salvando, setSalvando] = useState(false)

  useEffect(() => {
    setNome(planejamento?.nome ?? '')
    setErro(null)
  }, [planejamento])

  async function salvar() {
    if (!planejamento) return
    const novo = nome.trim()
    if (!novo) return setErro('Informe o nome do planejamento')
    if (novo.length > 100) return setErro('O nome tem no máximo 100 caracteres')
    if (novo === planejamento.nome) return aoFechar()
    setSalvando(true)
    try {
      await api.atualizarPlanejamento(planejamento.id, { nome: novo })
      aoFechar()
      await aoRenomear(novo)
    } catch (e) {
      setErro(e instanceof ErroApi ? (e.doCampo('nome') ?? e.message) : 'Não foi possível renomear')
    } finally {
      setSalvando(false)
    }
  }

  return (
    <Dialogo
      titulo="Renomear planejamento"
      aberto={planejamento != null}
      aoFechar={aoFechar}
      acoes={
        <>
          <button type="button" className="botao discreto" onClick={aoFechar}>
            Cancelar
          </button>
          <button type="submit" form="form-renomear" className="botao primario" disabled={salvando}>
            Salvar
          </button>
        </>
      }
    >
      <form
        id="form-renomear"
        className="formulario"
        onSubmit={(e) => {
          e.preventDefault()
          void salvar()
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

function EstadoVazio() {
  return (
    <>
      <section className="vazio-planejamentos">
        <IlustracaoVazio />
        <h2>Seu próximo capítulo começa aqui.</h2>
        <p className="texto-apoio">
          Você ainda não criou um planejamento. Explore as disciplinas, descubra o que elas desbloqueiam e desenhe seu
          caminho até a formatura.
        </p>
        <a className="botao primario" href={hrefDe('simulacao')}>
          Criar meu primeiro planejamento →
        </a>
        <small>Experimente à vontade. A simulação não altera sua matrícula.</small>
      </section>
      <ol className="passos-planejamento">
        <li>
          <strong>Escolha seu semestre</strong>
          <span>Comece pelo período que deseja planejar.</span>
        </li>
        <li>
          <strong>Explore possibilidades</strong>
          <span>Veja pré-requisitos e próximos desbloqueios.</span>
        </li>
        <li>
          <strong>Salve seu percurso</strong>
          <span>Retome o plano e acompanhe sua previsão.</span>
        </li>
      </ol>
    </>
  )
}

function IconeCaderno() {
  return (
    <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.5">
      <rect x="6" y="3.5" width="13" height="17" rx="1.5" />
      <path d="M9.5 3.5v17M4 7h4M4 10.5h4M4 14h4M4 17.5h4" strokeLinecap="round" />
    </svg>
  )
}

function IconeLampada() {
  return (
    <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden>
      <path d="M9 18h6M10 21h4M12 3a6 6 0 0 0-3.5 10.9c.6.5 1 1.2 1 2V16h5v-.1c0-.8.4-1.5 1-2A6 6 0 0 0 12 3z" />
    </svg>
  )
}

function IlustracaoVazio() {
  return (
    <svg className="ilustracao-vazio" viewBox="0 0 220 140" width="220" height="140" aria-hidden>
      <circle cx="110" cy="70" r="70" fill="#f6f1e8" />
      <path d="M20 108c20-6 22-40 40-44" fill="none" stroke="#c9c3b8" strokeWidth="1.5" strokeDasharray="3 4" />
      <circle cx="18" cy="108" r="4.5" fill="#fff" stroke="#2f6b45" strokeWidth="2" />
      <path d="M150 60c10-6 20-14 32-14" fill="none" stroke="#c9c3b8" strokeWidth="1.5" strokeDasharray="3 4" />
      <circle cx="192" cy="45" r="9" fill="#fff4e5" stroke="#efcd99" />
      <path d="M192 40v10M187 45h10" stroke="#965a12" strokeWidth="1.5" strokeLinecap="round" />
      <rect x="86" y="20" width="80" height="102" rx="4" fill="#eef0f8" stroke="#d6d0c6" transform="rotate(-6 126 71)" />
      <rect x="78" y="12" width="80" height="102" rx="4" fill="#fff" stroke="#d6d0c6" />
      <path d="M88 12v102" stroke="#e5e1da" />
      <rect x="96" y="30" width="32" height="4" rx="2" fill="#3d4f91" />
      <rect x="96" y="45" width="6" height="6" fill="#2f6b45" />
      <rect x="108" y="47" width="36" height="2" rx="1" fill="#e5e1da" />
      <rect x="96" y="60" width="6" height="6" fill="#eef0f8" />
      <rect x="108" y="62" width="30" height="2" rx="1" fill="#e5e1da" />
      <rect x="96" y="75" width="6" height="6" fill="#eef0f8" />
      <rect x="108" y="77" width="36" height="2" rx="1" fill="#e5e1da" />
    </svg>
  )
}
