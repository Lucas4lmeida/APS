import { useEffect, useMemo, useState } from 'react'
import { api, ErroApi } from '../api'
import { CartaoDisciplina } from '../componentes/CartaoDisciplina'
import { QuadroSemestres } from '../componentes/QuadroSemestres'
import { hrefDe, lerParametro } from '../navegacao'
import { corDoSemestre, lerCores, somarSemestre } from '../simulacao'
import type {
  DiaSemana,
  Disciplina,
  FluxoDetalhe,
  HorarioIndisponivel,
  Oferta,
  OfertasDoPeriodo,
  PeriodoMatricula,
  PlanejamentoFluxograma,
  PlanejamentoResumo,
  Usuario,
} from '../tipos'

function mensagem(e: unknown, padrao: string) {
  if (e instanceof ErroApi) {
    return e.detalhes.length > 0 ? `${e.message}: ${e.detalhes.map((d) => d.mensagem).join('; ')}` : e.message
  }
  return padrao
}

/** "2026.2" → posição contínua, para contar semestres entre dois semestres letivos. */
function indice(semestreLetivo: string) {
  const [ano, periodo] = semestreLetivo.split('.').map(Number)
  return ano * 2 + periodo - 1
}

function hojeIso() {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/** "2027-01-10" → "10/01/2027". */
function data(iso: string) {
  const [a, m, d] = iso.split('-')
  return `${d}/${m}/${a}`
}

const ORDEM_DIAS: DiaSemana[] = ['SEG', 'TER', 'QUA', 'QUI', 'SEX', 'SAB', 'DOM']
const DIA_PLURAL: Record<DiaSemana, string> = {
  SEG: 'segundas',
  TER: 'terças',
  QUA: 'quartas',
  QUI: 'quintas',
  SEX: 'sextas',
  SAB: 'sábados',
  DOM: 'domingos',
}

interface Trecho {
  dia: DiaSemana
  inicio: string
  fim: string
}

/** Mesma regra do back (arquitetura, seção 5): mesmo dia, inicio1 < fim2 e inicio2 < fim1. */
function cruzamento(a: Trecho, b: Trecho): Trecho | null {
  if (a.dia !== b.dia || !(a.inicio < b.fim && b.inicio < a.fim)) return null
  return { dia: a.dia, inicio: a.inicio > b.inicio ? a.inicio : b.inicio, fim: a.fim < b.fim ? a.fim : b.fim }
}

function blocos(o: Oferta): Trecho[] {
  return o.cargaFlexivel ? [] : o.blocos.map((b) => ({ dia: b.dia, inicio: b.horaInicio, fim: b.horaFim }))
}

/** "às terças e quintas, das 15:00 às 16:00", ou dia a dia quando os horários mudam. */
function quando(trechos: Trecho[]) {
  const ordenados = [...trechos].sort((a, b) => ORDEM_DIAS.indexOf(a.dia) - ORDEM_DIAS.indexOf(b.dia))
  const [primeiro] = ordenados
  if (ordenados.every((t) => t.inicio === primeiro.inicio && t.fim === primeiro.fim)) {
    const dias = [...new Set(ordenados.map((t) => DIA_PLURAL[t.dia]))]
    const lista = dias.length > 1 ? `${dias.slice(0, -1).join(', ')} e ${dias.at(-1)}` : dias[0]
    return `às ${lista}, das ${primeiro.inicio} às ${primeiro.fim}`
  }
  return ordenados.map((t) => `${t.dia} ${t.inicio}–${t.fim}`).join(', ')
}

interface Conflito {
  chave: string
  /** Disciplinas envolvidas; uma só quando é com horário indisponível. */
  ids: number[]
  codigos: string[]
  indisponivel: boolean
  trechos: Trecho[]
}

function calcularConflitos(selecionadas: Oferta[], horarios: HorarioIndisponivel[]): Conflito[] {
  const conflitos: Conflito[] = []
  for (let i = 0; i < selecionadas.length; i++) {
    for (let j = i + 1; j < selecionadas.length; j++) {
      const a = selecionadas[i]
      const b = selecionadas[j]
      const trechos = blocos(a).flatMap((x) => blocos(b).map((y) => cruzamento(x, y))).filter((t) => t != null)
      if (trechos.length > 0) {
        conflitos.push({
          chave: `${a.disciplinaId}-${b.disciplinaId}`,
          ids: [a.disciplinaId, b.disciplinaId],
          codigos: [a.codigo, b.codigo],
          indisponivel: false,
          trechos,
        })
      }
    }
  }
  const pessoais = horarios.map((h) => ({ dia: h.dia, inicio: h.horaInicio, fim: h.horaFim }))
  for (const o of selecionadas) {
    const trechos = blocos(o).flatMap((x) => pessoais.map((y) => cruzamento(x, y))).filter((t) => t != null)
    if (trechos.length > 0) {
      conflitos.push({ chave: `${o.disciplinaId}-h`, ids: [o.disciplinaId], codigos: [o.codigo], indisponivel: true, trechos })
    }
  }
  return conflitos
}

/** Blocos agrupados por intervalo: "TER / QUI" + "14:00–16:00". */
function horarioDaTurma(o: Oferta) {
  if (o.cargaFlexivel) return [{ dias: 'Carga', horas: 'flexível' }]
  const porIntervalo = new Map<string, DiaSemana[]>()
  for (const b of o.blocos) {
    const chave = `${b.horaInicio}–${b.horaFim}`
    porIntervalo.set(chave, [...(porIntervalo.get(chave) ?? []), b.dia])
  }
  return [...porIntervalo].map(([horas, dias]) => ({ dias: dias.join(' / '), horas }))
}

interface Base {
  curso: string
  fluxo: FluxoDetalhe
  periodos: PeriodoMatricula[]
  planejamentos: PlanejamentoResumo[]
  horarios: HorarioIndisponivel[]
}

/** HU14 a HU17: seleção do semestre do planejamento que cai no período aberto (Figma "Matrícula do período"). */
export function Matricula({ usuario }: { usuario: Usuario }) {
  const [base, setBase] = useState<Base | null>(null)
  const [erro, setErro] = useState<string | null>(null)

  useEffect(() => {
    api
      .fluxograma(usuario.id)
      .then(async (fluxograma) => {
        const [periodos, planejamentos, horarios] = await Promise.all([
          api.periodos(fluxograma.fluxo.curso.id),
          api.planejamentos(usuario.id),
          api.horariosIndisponiveis(usuario.id),
        ])
        setBase({ curso: fluxograma.fluxo.curso.nome, fluxo: fluxograma.fluxo, periodos, planejamentos, horarios })
      })
      .catch((e) => setErro(mensagem(e, 'Erro ao carregar a matrícula do período')))
  }, [usuario.id])

  if (erro) {
    return (
      <main className="pagina matricula">
        <p className="alerta erro" role="alert">
          {erro}
        </p>
      </main>
    )
  }
  if (!base) {
    return (
      <main className="pagina matricula">
        <p className="carregando">Carregando…</p>
      </main>
    )
  }

  const aberto = base.periodos.find((p) => p.aberto)
  if (!aberto) return <ForaDoPeriodo base={base} />
  return <PeriodoAberto base={base} periodo={aberto} />
}

function Cabecalho({ curso, subtitulo, acao }: { curso: string; subtitulo: string; acao?: React.ReactNode }) {
  return (
    <div className="cabecalho-pagina">
      <div>
        <p className="sobretitulo">{curso}</p>
        <h1>Matrícula do período</h1>
        <p className="texto-apoio">{subtitulo}</p>
      </div>
      {acao}
    </div>
  )
}

/** HU14 fora do período: sem horário nem professor, só código, nome e pré-requisitos (Figma "fora do período"). */
function ForaDoPeriodo({ base }: { base: Base }) {
  const hoje = hojeIso()
  const encerrado = base.periodos.filter((p) => p.dataFim < hoje).sort((a, b) => b.dataFim.localeCompare(a.dataFim))[0]
  const proximo = base.periodos
    .filter((p) => p.dataInicio > hoje)
    .sort((a, b) => a.dataInicio.localeCompare(b.dataInicio))[0]
  const [ofertas, setOfertas] = useState<OfertasDoPeriodo | null>(null)

  useEffect(() => {
    if (!proximo) return
    api
      .ofertas(proximo.id, base.fluxo.id)
      .then(setOfertas)
      .catch(() => setOfertas(null))
  }, [proximo?.id, base.fluxo.id])

  const porId = new Map<number, Disciplina>(
    [...base.fluxo.semestres.flatMap((s) => s.disciplinas), ...base.fluxo.optativas, ...base.fluxo.externas].map(
      (d) => [d.id, d],
    ),
  )
  const situacao = [
    encerrado && `O período de ${encerrado.semestreLetivo} foi encerrado.`,
    proximo
      ? `O ${encerrado ? 'de' : 'período de'} ${proximo.semestreLetivo} começa em ${data(proximo.dataInicio)}.`
      : encerrado
        ? 'O próximo ainda não tem datas.'
        : 'Ainda não há período de matrícula com datas definidas.',
  ]
    .filter(Boolean)
    .join(' ')

  return (
    <main className="pagina matricula">
      <Cabecalho
        curso={base.curso}
        subtitulo="Horários e professores das ofertas aparecem aqui durante o período de matrícula."
        acao={
          <a className="botao primario" href={hrefDe('planejamentos')}>
            Ver meus planejamentos
          </a>
        }
      />
      <p className="texto-apoio">Nenhum período de matrícula aberto</p>
      <section className="matricula-vazia">
        <h2>A próxima matrícula ainda não começou.</h2>
        <p className="texto-apoio">
          As datas são definidas pela administração. Enquanto isso, as disciplinas aparecem só com nome, código e
          pré-requisitos, sem horário nem professor.
        </p>
        <a className="botao primario" href={hrefDe('simulacao')}>
          Continuar meu planejamento →
        </a>
        <small>{situacao}</small>
      </section>

      {ofertas && ofertas.ofertas.length > 0 && (
        <section className="matricula-coluna matricula-sem-horario">
          <header>
            <h2>Ofertas de {ofertas.periodo.semestreLetivo}</h2>
            <span className="selo neutro">{ofertas.ofertas.length} disciplinas</span>
          </header>
          <ul>
            {ofertas.ofertas.map((o) => {
              const pre = porId.get(o.disciplinaId)?.preRequisitos.map((id) => porId.get(id)?.codigo ?? '?') ?? []
              return (
                <li key={o.disciplinaId}>
                  <span className="codigo">{o.codigo}</span>
                  <span className="nome">{o.nome}</span>
                  <small>{pre.length > 0 ? `Pré-requisitos: ${pre.join(', ')}` : 'Sem pré-requisito'}</small>
                </li>
              )
            })}
          </ul>
        </section>
      )}

      <ol className="matricula-passos">
        <li>
          <strong>Monte seu planejamento</strong>
          <span>Escolha as disciplinas semestre a semestre.</span>
        </li>
        <li>
          <strong>
            <a href={hrefDe('horarios-indisponiveis')}>Informe seus horários</a>
          </strong>
          <span>Cadastre quando você não pode ter aula.</span>
        </li>
        <li>
          <strong>Volte na matrícula</strong>
          <span>Horários e professores aparecem aqui.</span>
        </li>
      </ol>
    </main>
  )
}

function PeriodoAberto({ base, periodo }: { base: Base; periodo: PeriodoMatricula }) {
  const { planejamentos } = base
  const [planejamentoId, setPlanejamentoId] = useState<number | null>(() => {
    const pedido = Number(lerParametro('planejamento'))
    if (planejamentos.some((p) => p.id === pedido)) return pedido
    // HU14: o principal por padrão.
    return (planejamentos.find((p) => p.principal) ?? planejamentos[0])?.id ?? null
  })
  const [dados, setDados] = useState<{ fluxograma: PlanejamentoFluxograma; ofertas: Oferta[] } | null>(null)
  const [selecao, setSelecao] = useState<Set<number>>(new Set())
  const [alterado, setAlterado] = useState(false)
  const [salvando, setSalvando] = useState(false)
  const [aviso, setAviso] = useState<{ tipo: 'erro' | 'sucesso'; texto: string } | null>(null)
  const [recarga, setRecarga] = useState(0)

  const plano = planejamentos.find((p) => p.id === planejamentoId)
  const numero = plano ? indice(periodo.semestreLetivo) - indice(plano.semestreInicial) + 1 : 0

  useEffect(() => {
    if (!plano) return
    setDados(null)
    Promise.all([api.fluxogramaDoPlanejamento(plano.id), api.ofertas(periodo.id, plano.fluxoId)])
      .then(([fluxograma, ofertas]) => {
        setDados({ fluxograma, ofertas: ofertas.ofertas })
        setSelecao(new Set(fluxograma.semestres[numero - 1]?.selecionadas ?? []))
        setAlterado(false)
      })
      .catch((e) => setAviso({ tipo: 'erro', texto: mensagem(e, 'Erro ao carregar as ofertas') }))
  }, [plano?.id, periodo.id, numero, recarga])

  const subtitulo = `Organize sua seleção para ${periodo.semestreLetivo}. Um semestre que cabe no seu percurso, e na sua agenda.`

  const calculo = useMemo(() => {
    if (!dados || numero < 1) return null
    const { fluxograma, ofertas } = dados
    const semestre = fluxograma.semestres[numero - 1]
    // Pré-requisitos cumpridos até este semestre do plano (inclui as já escolhidas nele).
    const selecionaveis = new Set([
      ...(semestre ? semestre.disponiveis : fluxograma.disponiveisAoFinal),
      ...(semestre?.selecionadas ?? []),
    ])
    const ofertaPorId = new Map(ofertas.map((o) => [o.disciplinaId, o]))
    const escolhidas = ofertas.filter((o) => selecao.has(o.disciplinaId) && selecionaveis.has(o.disciplinaId))
    const semOferta = [...selecao].filter((id) => !ofertaPorId.has(id))
    // Em que semestre do plano (1 = primeiro) está cada disciplina dos outros semestres.
    const planejadaEm = new Map<number, number>()
    fluxograma.semestres.forEach((s, i) => {
      if (i !== numero - 1) s.selecionadas.forEach((id) => planejadaEm.set(id, i + 1))
    })
    return {
      selecionaveis,
      ofertaPorId,
      planejadaEm,
      escolhidas,
      semOferta,
      conflitos: calcularConflitos(escolhidas, base.horarios),
    }
  }, [dados, numero, selecao, base.horarios])

  function alternar(id: number) {
    setSelecao((atual) => {
      const nova = new Set(atual)
      if (nova.has(id)) nova.delete(id)
      else nova.add(id)
      return nova
    })
    setAlterado(true)
    setAviso(null)
  }

  async function salvar(confirmar: boolean) {
    if (!dados || !plano) return
    // Os outros semestres ficam como estão; o que foi escolhido agora sai deles para não repetir.
    const semestres = dados.fluxograma.semestres.map((s) => s.selecionadas.filter((id) => !selecao.has(id)))
    while (semestres.length < numero) semestres.push([])
    semestres[numero - 1] = [...selecao]
    setSalvando(true)
    setAviso(null)
    try {
      await api.atualizarPlanejamento(plano.id, {
        semestres: semestres.map((disciplinas) => ({ disciplinas })),
        ...(confirmar ? { confirmarSelecao: true, periodoId: periodo.id } : {}),
      })
      setAviso({
        tipo: 'sucesso',
        texto: confirmar
          ? `Seleção de ${periodo.semestreLetivo} confirmada no planejamento "${plano.nome}". Nenhuma matrícula oficial foi feita.`
          : `Rascunho salvo no planejamento "${plano.nome}".`,
      })
      setRecarga((n) => n + 1)
    } catch (e) {
      setAviso({ tipo: 'erro', texto: mensagem(e, 'Não foi possível salvar a seleção') })
    } finally {
      setSalvando(false)
    }
  }

  if (planejamentos.length === 0 || !plano) {
    return (
      <main className="pagina matricula">
        <Cabecalho curso={base.curso} subtitulo={subtitulo} />
        <p className="texto-apoio">
          A seleção do período parte de um planejamento salvo. <a href={hrefDe('simulacao')}>Monte um na Simulação</a>{' '}
          e volte aqui.
        </p>
      </main>
    )
  }

  const barra = (
    <section className="matricula-filtros">
      <div>
        <small>Período letivo</small>
        <strong>{periodo.semestreLetivo}</strong>
      </div>
      <label>
        <small>Planejamento</small>
        <select
          value={plano.id}
          onChange={(e) => {
            setPlanejamentoId(Number(e.target.value))
            setAviso(null)
          }}
        >
          {planejamentos.map((p) => (
            <option key={p.id} value={p.id}>
              {p.nome}
              {p.principal ? ' (principal)' : ''}
            </option>
          ))}
        </select>
      </label>
      <span className="texto-apoio">
        Matriz {plano.fluxoNome}
        {numero >= 1 && ` · semestre ${numero} do plano`} · padrão: o principal
      </span>
      <span className="selo selo-rascunho">Rascunho de matrícula</span>
    </section>
  )

  if (numero < 1) {
    return (
      <main className="pagina matricula">
        <Cabecalho curso={base.curso} subtitulo={subtitulo} />
        {barra}
        <p className="texto-apoio">
          O planejamento "{plano.nome}" começa em {plano.semestreInicial}, depois deste período. Escolha outro
          planejamento.
        </p>
      </main>
    )
  }

  if (!calculo) {
    return (
      <main className="pagina matricula">
        <Cabecalho curso={base.curso} subtitulo={subtitulo} />
        {barra}
        {aviso && <p className={`alerta ${aviso.tipo}`}>{aviso.texto}</p>}
        {!aviso && <p className="carregando">Carregando as ofertas…</p>}
      </main>
    )
  }

  const { selecionaveis, ofertaPorId, planejadaEm, escolhidas, semOferta, conflitos } = calculo
  const creditos = escolhidas.reduce((n, o) => n + o.creditos, 0)
  const nObrigatorias = escolhidas.filter((o) => o.tipo === 'OBRIGATORIA').length
  const nOptativas = escolhidas.length - nObrigatorias
  const cores = lerCores()
  const letivo = (k: number) => somarSemestre(plano.semestreInicial, k - 1)

  function cartao(d: Disciplina) {
    const comum = { esmaecida: false, aoClicar: () => alternar(d.id) }
    const oferta = ofertaPorId.get(d.id)
    const detalhe = oferta
      ? [horarioDaTurma(oferta).map((h) => `${h.dias} ${h.horas}`).join(' · '), oferta.professor].filter(Boolean)
      : undefined
    if (d.tipo === 'EXTERNA' || d.estado === 'CURSADA' || d.estado === 'CURSANDO') {
      return <CartaoDisciplina key={d.id} {...comum} disciplina={d} desabilitada dica="Já cursada: não entra na matrícula" />
    }
    if (selecao.has(d.id)) {
      const meus = conflitos.filter((c) => c.ids.includes(d.id))
      const aviso = !oferta
        ? `Sem oferta em ${periodo.semestreLetivo}`
        : meus
            .map((c) =>
              c.indisponivel ? 'Horário indisponível' : `Conflito com ${c.codigos.find((cod) => cod !== d.codigo)}`,
            )
            .join('; ') || undefined
      return (
        <CartaoDisciplina
          key={d.id}
          {...comum}
          disciplina={{ ...d, estado: 'DISPONIVEL' }}
          rotulo="Selecionada"
          pino={{ texto: periodo.semestreLetivo, cor: corDoSemestre(numero, cores), aviso }}
          detalhe={detalhe}
          dica="Clique para tirar da seleção"
        />
      )
    }
    const outro = planejadaEm.get(d.id)
    const pino = outro ? { texto: letivo(outro), cor: corDoSemestre(outro, cores) } : undefined
    if (oferta && selecionaveis.has(d.id)) {
      return (
        <CartaoDisciplina
          key={d.id}
          {...comum}
          disciplina={{ ...d, estado: 'DISPONIVEL' }}
          rotulo={`Ofertada em ${periodo.semestreLetivo}`}
          pino={pino}
          detalhe={detalhe}
          dica={
            outro
              ? `Planejada para ${letivo(outro)}. Clique para trazer para ${periodo.semestreLetivo}`
              : `Clique para escolher em ${periodo.semestreLetivo}`
          }
        />
      )
    }
    return (
      <CartaoDisciplina
        key={d.id}
        {...comum}
        disciplina={{ ...d, estado: 'BLOQUEADA' }}
        rotulo={pino ? 'Planejada' : selecionaveis.has(d.id) ? 'Sem oferta' : 'Bloqueada'}
        pino={pino}
        desabilitada
        dica={
          selecionaveis.has(d.id)
            ? `Sem oferta em ${periodo.semestreLetivo}`
            : `Pré-requisito pendente para ${periodo.semestreLetivo}`
        }
      />
    )
  }

  const codigoPorId = new Map(
    [...dados!.fluxograma.fluxo.semestres.flatMap((s) => s.disciplinas), ...dados!.fluxograma.fluxo.optativas].map(
      (d) => [d.id, d.codigo],
    ),
  )

  return (
    <main className="pagina matricula">
      <Cabecalho curso={base.curso} subtitulo={subtitulo} />
      {barra}

      {conflitos.length > 0 && (
        <div className="alerta aviso" role="status">
          <strong>
            {conflitos.length === 1 ? '1 conflito de horário' : `${conflitos.length} conflitos de horário`} na
            seleção
          </strong>
          <ul>
            {conflitos.map((c) => (
              <li key={c.chave}>
                {c.indisponivel
                  ? `${c.codigos[0]} tem aula num horário indisponível, ${quando(c.trechos)}.`
                  : `${c.codigos[0]} e ${c.codigos[1]} se sobrepõem ${quando(c.trechos)}.`}
              </li>
            ))}
          </ul>
        </div>
      )}
      <p className="matricula-horarios texto-apoio">
        {base.horarios.length === 0
          ? 'Nenhum horário indisponível cadastrado. '
          : 'Os avisos consideram também os seus horários indisponíveis. '}
        <a href={hrefDe('horarios-indisponiveis')}>
          {base.horarios.length === 0 ? 'Informar horários indisponíveis' : 'Editar horários indisponíveis'}
        </a>
      </p>
      {semOferta.length > 0 && (
        <p className="alerta info">
          {semOferta.map((id) => codigoPorId.get(id) ?? id).join(', ')}{' '}
          {semOferta.length === 1 ? 'está' : 'estão'} no seu planejamento para {periodo.semestreLetivo}, mas sem
          oferta neste período.
        </p>
      )}

      <section className="quadro">
        <ul className="legenda" aria-label="Legenda">
          <li className="estado-disponivel">
            <span className="ponto" /> Ofertada em {periodo.semestreLetivo}, pré-requisitos cumpridos
          </li>
          <li className="estado-bloqueada">
            <span className="ponto" /> Sem oferta ou bloqueada
          </li>
          <li className="plano-legenda-feita">
            <span className="ponto" /> Já cursada ou cursando
          </li>
          <li className="tracejada">Optativa</li>
          <li className="texto-apoio">O selo mostra o semestre do planejamento em que a disciplina está.</li>
        </ul>
        <QuadroSemestres fluxo={dados!.fluxograma.fluxo} cartao={cartao} />
      </section>

      <section className="matricula-resumo">
        <div>
          <h2>
            {selecao.size} {selecao.size === 1 ? 'disciplina selecionada' : 'disciplinas selecionadas'}
          </h2>
          <small>
            {nObrigatorias} {nObrigatorias === 1 ? 'obrigatória' : 'obrigatórias'} + {nOptativas}{' '}
            {nOptativas === 1 ? 'optativa' : 'optativas'}
            {conflitos.length > 0 &&
              ` · ${conflitos.length} ${conflitos.length === 1 ? 'conflito a resolver' : 'conflitos a resolver'}`}
          </small>
        </div>
        <div className="matricula-creditos">
          <strong>{creditos} créditos</strong>
          <small>ofertados e selecionados</small>
        </div>
        <button type="button" className="botao primario" disabled={salvando} onClick={() => void salvar(false)}>
          Salvar rascunho
        </button>
        <button
          type="button"
          className="botao secundario"
          disabled={salvando || conflitos.length > 0}
          title={conflitos.length > 0 ? 'Resolva os conflitos de horário para confirmar' : undefined}
          onClick={() => void salvar(true)}
        >
          Confirmar seleção
        </button>
      </section>
      {aviso && (
        <p className={`alerta ${aviso.tipo}`} role={aviso.tipo === 'erro' ? 'alert' : 'status'}>
          {aviso.texto}
        </p>
      )}
      <p className="texto-apoio matricula-nota">
        A seleção é um rascunho de planejamento. Nenhuma matrícula oficial é realizada por esta tela.
      </p>
      {alterado && <p className="texto-apoio matricula-nota">Há mudanças ainda não salvas.</p>}
      <p className="rodape-pagina">Seu caminho, com mais clareza. A simulação não substitui a matrícula oficial.</p>
    </main>
  )
}
