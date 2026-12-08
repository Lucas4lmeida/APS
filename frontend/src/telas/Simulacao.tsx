import { useEffect, useMemo, useState, type CSSProperties } from 'react'
import { api, ErroApi } from '../api'
import { CartaoDisciplina } from '../componentes/CartaoDisciplina'
import { Dialogo } from '../componentes/Dialogo'
import { hrefDe } from '../navegacao'
import { ordinalSemestre } from '../rotulos'
import { concluidasAntesDe, liberadas, primeiroSemestreDoPlano, somarSemestre } from '../simulacao'
import type { Disciplina, EstadoDisciplina, Fluxograma, PlanejamentoResumo, Usuario } from '../tipos'

// Cores dos semestres planejados; o aluno troca e a escolha fica guardada no navegador.
const PALETA = ['#3d4f91', '#b0472f', '#1f7a6d', '#8a5a00', '#7a3f8f', '#4f6b1f']
const NOME_COR: Record<string, string> = {
  '#3d4f91': 'azul',
  '#b0472f': 'vermelha',
  '#1f7a6d': 'verde',
  '#8a5a00': 'mostarda',
  '#7a3f8f': 'roxa',
  '#4f6b1f': 'oliva',
}
const CHAVE_CORES = 'aps.cores-planejamento'

function lerCores(): string[] {
  try {
    const lista = JSON.parse(localStorage.getItem(CHAVE_CORES) ?? '[]')
    return Array.isArray(lista) ? lista.filter((c) => PALETA.includes(c)) : []
  } catch {
    return []
  }
}

/** Parâmetro numérico do hash: #/simulacao?planejamento=12 (Meus planejamentos, T13), #/simulacao?fluxo=3 (HU12). */
function lerId(nome: 'planejamento' | 'fluxo'): number | null {
  const consulta = window.location.hash.split('?')[1]
  const id = Number(new URLSearchParams(consulta).get(nome))
  return Number.isInteger(id) && id > 0 ? id : null
}

const lerPlanejamentoId = () => lerId('planejamento')

/**
 * HU10 e HU15: simulação no quadro da matriz. Cada disciplina escolhida ganha o selo do semestre letivo em que
 * foi planejada, na cor desse semestre; cursadas e cursando não podem ser escolhidas.
 */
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
  // Semestre planejado que recebe os cliques (1 = primeiro)
  const [ativo, setAtivo] = useState(1)
  const [cores, setCores] = useState<string[]>(lerCores)
  const [busca, setBusca] = useState('')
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
        setAtivo(1)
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

  // Concluídas antes de cada semestre planejado (cursadas, cursando e as planejadas nos anteriores).
  const concluidasEm = useMemo(
    () => selecao.map((_, i) => concluidasAntesDe(i + 1, estados, selecao)),
    [estados, selecao],
  )

  // Em que semestre planejado (1 = primeiro) cada disciplina está.
  const planejadaEm = useMemo(() => {
    const mapa = new Map<number, number>()
    selecao.forEach((ids, i) => ids.forEach((id) => mapa.set(id, i + 1)))
    return mapa
  }, [selecao])

  // HU10: o que a seleção do semestre escolhido libera para o seguinte, recalculado a cada clique.
  const liberaProximo = useMemo(
    () => new Set(liberadas(todas, concluidasEm[ativo - 1] ?? new Set(), selecao[ativo - 1] ?? []).map((d) => d.id)),
    [todas, concluidasEm, selecao, ativo],
  )

  const inicial = planejamento?.semestreInicial ?? inicialNovo
  const letivo = (k: number) => somarSemestre(inicial, k - 1)
  const cor = (k: number) => cores[k - 1] ?? PALETA[(k - 1) % PALETA.length]

  const jaFeita = (d: Disciplina) => d.estado === 'CURSADA' || d.estado === 'CURSANDO'
  const faltamPara = (d: Disciplina, k: number) => {
    const concluidas = concluidasEm[k - 1] ?? new Set<number>()
    return d.preRequisitos.filter((r) => !concluidas.has(r))
  }
  const cabeEm = (d: Disciplina, k: number) => d.tipo !== 'EXTERNA' && !jaFeita(d) && faltamPara(d, k).length === 0
  const codigos = (ids: number[]) => ids.map((id) => porId.get(id)?.codigo ?? id).join(', ')

  const creditosDe = (ids: number[]) => ids.reduce((soma, id) => soma + (porId.get(id)?.creditos ?? 0), 0)

  // O que já foi feito, o que está planejado e o que falta (HU15 para as optativas).
  const feitas = todas.filter((d) => d.tipo !== 'EXTERNA' && jaFeita(d)).length
  const planejadas = planejadaEm.size
  const obrigatoriasSemPlano = todas.filter(
    (d) => d.tipo === 'OBRIGATORIA' && !jaFeita(d) && !planejadaEm.has(d.id),
  ).length
  const optativosPlanejados = selecao.flat().reduce((soma, id) => {
    const d = porId.get(id)
    return d?.tipo === 'OPTATIVA' ? soma + d.creditos : soma
  }, 0)
  const optativosJa = dados ? dados.resumo.creditosOptativosCursados + dados.resumo.creditosOptativosCursando : 0
  const optativosExigidos = dados?.fluxo.creditosOptativosExigidos ?? 0
  const optativosFaltam = Math.max(0, optativosExigidos - optativosJa - optativosPlanejados)
  const comAviso = [...planejadaEm].filter(([id, k]) => !cabeEm(porId.get(id)!, k)).length

  // Um clique põe a disciplina no semestre escolhido na barra; outro clique tira.
  function alternar(d: Disciplina) {
    const k = planejadaEm.get(d.id)
    setSelecao((anterior) => {
      const nova = anterior.map((ids) => ids.filter((x) => x !== d.id))
      if (k !== ativo) nova[ativo - 1].push(d.id)
      return nova
    })
  }

  function adicionarSemestre() {
    setSelecao((anterior) => [...anterior, []])
    setAtivo(selecao.length + 1)
  }

  function removerUltimo() {
    setSelecao((anterior) => anterior.slice(0, -1))
    setAtivo((a) => Math.min(a, selecao.length - 1))
  }

  function escolherCor(k: number, nova: string) {
    setCores((anterior) => {
      const lista = Array.from({ length: Math.max(anterior.length, k) }, (_, i) => anterior[i] ?? cor(i + 1))
      lista[k - 1] = nova
      localStorage.setItem(CHAVE_CORES, JSON.stringify(lista))
      return lista
    })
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

  const { fluxo } = dados
  const termo = busca.trim().toLowerCase()
  const confere = (d: Disciplina) =>
    !termo || d.codigo.toLowerCase().includes(termo) || d.nome.toLowerCase().includes(termo)

  const cartao = (d: Disciplina) => {
    const k = planejadaEm.get(d.id)
    const comum = { esmaecida: !confere(d), aoClicar: () => alternar(d) }
    if (d.tipo === 'EXTERNA' || jaFeita(d)) {
      return <CartaoDisciplina key={d.id} {...comum} disciplina={d} desabilitada dica="Já cursada: não entra no planejamento" />
    }
    if (k) {
      const faltam = faltamPara(d, k)
      const aviso = faltam.length ? `Pré-requisito pendente em ${letivo(k)}: ${codigos(faltam)}` : undefined
      const podeMover = k === ativo || cabeEm(d, ativo)
      return (
        <CartaoDisciplina
          key={d.id}
          {...comum}
          disciplina={{ ...d, estado: 'DISPONIVEL' }}
          rotulo="Planejada"
          pino={{ texto: letivo(k), cor: cor(k), aviso }}
          desabilitada={!podeMover}
          dica={
            k === ativo
              ? 'Clique para tirar deste semestre'
              : podeMover
                ? `Clique para passar para ${letivo(ativo)}`
                : `Escolha ${letivo(k)} na barra para tirar`
          }
        />
      )
    }
    if (cabeEm(d, ativo)) {
      return (
        <CartaoDisciplina
          key={d.id}
          {...comum}
          disciplina={{ ...d, estado: 'DISPONIVEL' }}
          rotulo={`Disponível em ${letivo(ativo)}`}
          dica={`Clique para planejar em ${letivo(ativo)}`}
        />
      )
    }
    if (liberaProximo.has(d.id)) {
      return (
        <CartaoDisciplina
          key={d.id}
          {...comum}
          disciplina={{ ...d, estado: 'BLOQUEADA' }}
          destaque="libera"
          rotulo={`Disponível em ${letivo(ativo + 1)}`}
          desabilitada
          dica={`Liberada pelo que você planejou em ${letivo(ativo)}`}
        />
      )
    }
    return (
      <CartaoDisciplina
        key={d.id}
        {...comum}
        disciplina={{ ...d, estado: 'BLOQUEADA' }}
        rotulo="Bloqueada"
        desabilitada
        dica={`Antes de ${letivo(ativo)} falta: ${codigos(faltamPara(d, ativo))}`}
      />
    )
  }

  const ultimoVazio = selecao.length > 1 && selecao[selecao.length - 1].length === 0

  return (
    <main className="pagina simulacao">
      <div className="cabecalho-pagina">
        <div>
          <p className="sobretitulo">{fluxo.curso.nome}</p>
          <h1>Simulação do percurso</h1>
          <p className="texto-apoio">
            Escolha um semestre na barra e clique nas disciplinas que pretende cursar nele. Cada semestre fica com a sua
            cor.
          </p>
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

      <section className="resumo plano-resumo" aria-label="O que já foi feito e o que falta">
        <div className="resumo-numero cursada">
          <strong>{String(feitas).padStart(2, '0')}</strong>
          <span>já feitas</span>
          <small>cursadas ou cursando</small>
        </div>
        <div className="resumo-numero cursando">
          <strong>{String(planejadas).padStart(2, '0')}</strong>
          <span>planejadas</span>
          <small>
            em {selecao.filter((ids) => ids.length).length}{' '}
            {selecao.filter((ids) => ids.length).length === 1 ? 'semestre' : 'semestres'}
          </small>
        </div>
        <div className="resumo-numero disponivel">
          <strong>{String(obrigatoriasSemPlano).padStart(2, '0')}</strong>
          <span>obrigatórias faltando</span>
          <small>ainda sem semestre</small>
        </div>
        <div className="resumo-numero optativa">
          <strong>{String(optativosJa + optativosPlanejados).padStart(2, '0')}</strong>
          <span>de {optativosExigidos} créditos optativos</span>
          <small>{optativosFaltam ? `faltam ${optativosFaltam}` : 'exigência cumprida'}</small>
        </div>
      </section>

      <section className="quadro">
        <div className="plano-barra">
          <span className="plano-barra-titulo">Planejando em</span>
          <div className="plano-semestres" role="radiogroup" aria-label="Semestre que você está planejando">
            {selecao.map((ids, i) => {
              const k = i + 1
              return (
                <button
                  key={k}
                  type="button"
                  role="radio"
                  aria-checked={k === ativo}
                  className={k === ativo ? 'plano-semestre ativo' : 'plano-semestre'}
                  style={{ '--cor-pino': cor(k) } as CSSProperties}
                  onClick={() => setAtivo(k)}
                >
                  <span className="plano-pino" aria-hidden />
                  <strong>{letivo(k)}</strong>
                  <small>
                    {ids.length} {ids.length === 1 ? 'disciplina' : 'disciplinas'} · {creditosDe(ids)} cr
                  </small>
                </button>
              )
            })}
            <button type="button" className="plano-novo" onClick={adicionarSemestre}>
              + {letivo(selecao.length + 1)}
            </button>
          </div>
          <div className="plano-cores">
            <span>Cor de {letivo(ativo)}:</span>
            {PALETA.map((c) => (
              <button
                key={c}
                type="button"
                className={c === cor(ativo) ? 'plano-cor escolhida' : 'plano-cor'}
                style={{ background: c }}
                aria-label={`Usar a cor ${NOME_COR[c]} em ${letivo(ativo)}`}
                aria-pressed={c === cor(ativo)}
                onClick={() => escolherCor(ativo, c)}
              />
            ))}
            {ultimoVazio && (
              <button type="button" className="botao-link" onClick={removerUltimo}>
                Remover {letivo(selecao.length)}
              </button>
            )}
            <input
              className="busca"
              type="search"
              placeholder="Buscar por nome ou código"
              value={busca}
              onChange={(e) => setBusca(e.target.value)}
            />
          </div>
        </div>

        <ul className="legenda" aria-label="Legenda">
          <li className="estado-disponivel">
            <span className="ponto" /> Disponível em {letivo(ativo)}
          </li>
          <li className="estado-bloqueada">
            <span className="ponto" /> Bloqueada
          </li>
          <li>
            <i className="chave libera" /> Liberada para {letivo(ativo + 1)} pelo que você escolheu
          </li>
          <li className="plano-legenda-feita">
            <span className="ponto" /> Já cursada ou cursando
          </li>
          <li className="tracejada">Optativa</li>
          <li className="texto-apoio">
            {comAviso > 0
              ? `${comAviso} ${comAviso === 1 ? 'disciplina planejada está' : 'disciplinas planejadas estão'} antes de um pré-requisito (⚠).`
              : 'Clique de novo numa disciplina planejada para tirá-la do semestre.'}
          </li>
        </ul>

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
                <p>
                  {optativosJa + optativosPlanejados} de {optativosExigidos} créditos
                </p>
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
      </section>

      <p className="nota">Você pode ajustar o planejamento antes de salvar. Nenhuma matrícula será realizada.</p>

      <div className="simulacao-acoes">
        <span className="texto-apoio">
          {planejadas} {planejadas === 1 ? 'disciplina planejada' : 'disciplinas planejadas'} ·{' '}
          {creditosDe(selecao.flat())} créditos
        </span>
        <button
          type="button"
          className="botao primario"
          disabled={salvando}
          onClick={() => (planejamento ? void salvar() : setPedindoNome(true))}
        >
          Salvar planejamento
        </button>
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
