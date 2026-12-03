import { useEffect, useMemo, useState } from 'react'
import { api, ErroApi } from '../../api'
import { Icone } from '../../componentes/Icone'
import { formatarHorario, lerHorario } from '../../horarios'
import type { DadosOferta, Disciplina, FluxoDetalhe, OfertasDoPeriodo, PeriodoMatricula, Usuario } from '../../tipos'
import { mensagemDe } from '../admin/comum'
import { CabecalhoCoordenacao, periodoEmDestaque, RodapeCoordenacao, useCursoEFluxos } from './comum'

/** O que a coordenação está editando em cada disciplina. */
interface Linha {
  ofertar: boolean
  horario: string
  professor: string
}

type Linhas = Record<number, Linha>

const VAZIA: Linha = { ofertar: false, horario: '', professor: '' }

function linhasDe(salvas: OfertasDoPeriodo): Linhas {
  return Object.fromEntries(
    salvas.ofertas.map((o) => [
      o.disciplinaId,
      { ofertar: true, horario: formatarHorario(o.cargaFlexivel, o.blocos), professor: o.professor },
    ]),
  )
}

/** Compara só o que importa para salvar: linhas não marcadas não contam. */
function assinatura(linhas: Linhas) {
  return JSON.stringify(
    Object.entries(linhas)
      .filter(([, l]) => l.ofertar)
      .map(([id, l]) => [Number(id), l.horario.trim(), l.professor.trim()])
      .sort((a, b) => (a[0] as number) - (b[0] as number)),
  )
}

/** Problemas de uma linha marcada, conferidos antes de enviar (o servidor confere de novo). */
function problemasDa(linha: Linha) {
  const problemas: { horario?: string; professor?: string } = {}
  const lido = lerHorario(linha.horario)
  if (!lido.ok) problemas.horario = lido.erro
  if (!linha.professor.trim()) problemas.professor = 'Informe o professor ou responsável'
  return problemas
}

/** HU05: Cadastrar oferta do período (Figma "Cadastrar oferta do período"). */
export function Ofertas({ usuario }: { usuario: Usuario }) {
  const { curso, fluxos, erro: erroCarga } = useCursoEFluxos(usuario.cursoId)
  const [periodos, setPeriodos] = useState<PeriodoMatricula[] | null>(null)
  const [periodoId, setPeriodoId] = useState<number | null>(null)
  const [fluxoId, setFluxoId] = useState<number | null>(null)
  const [detalhe, setDetalhe] = useState<FluxoDetalhe | null>(null)
  const [salvas, setSalvas] = useState<OfertasDoPeriodo | null>(null)
  const [linhas, setLinhas] = useState<Linhas>({})
  const [tentouSalvar, setTentouSalvar] = useState(false)
  const [errosServidor, setErrosServidor] = useState<Record<number, { horario?: string; professor?: string }>>({})
  const [enviando, setEnviando] = useState(false)
  const [erro, setErro] = useState<string | null>(null)
  const [sucesso, setSucesso] = useState<string | null>(null)

  useEffect(() => {
    if (!usuario.cursoId) return
    api
      .periodos(usuario.cursoId)
      .then((lista) => {
        setPeriodos(lista)
        setPeriodoId(periodoEmDestaque(lista)?.id ?? null)
      })
      .catch((e) => setErro(mensagemDe(e, 'Erro ao carregar os períodos de matrícula')))
  }, [usuario.cursoId])

  useEffect(() => {
    if (!fluxos?.length) return
    setFluxoId((fluxos.find((f) => f.rotulo === 'VIGENTE') ?? fluxos[0]).id)
  }, [fluxos])

  useEffect(() => {
    if (!fluxoId) return
    setDetalhe(null)
    api
      .fluxo(fluxoId)
      .then(setDetalhe)
      .catch((e) => setErro(mensagemDe(e, 'Erro ao carregar as disciplinas do fluxo')))
  }, [fluxoId])

  useEffect(() => {
    if (!periodoId || !fluxoId) return
    setSalvas(null)
    setErro(null)
    api
      .ofertas(periodoId, fluxoId)
      .then((resposta) => {
        setSalvas(resposta)
        setLinhas(linhasDe(resposta))
        setTentouSalvar(false)
        setErrosServidor({})
      })
      .catch((e) => setErro(mensagemDe(e, 'Erro ao carregar a oferta do período')))
  }, [periodoId, fluxoId])

  const alterada = !!salvas && assinatura(linhas) !== assinatura(linhasDe(salvas))

  // Avisa antes de sair da página com alterações não salvas
  useEffect(() => {
    if (!alterada) return
    const aoSair = (e: BeforeUnloadEvent) => e.preventDefault()
    window.addEventListener('beforeunload', aoSair)
    return () => window.removeEventListener('beforeunload', aoSair)
  }, [alterada])

  const secoes = useMemo(() => {
    if (!detalhe) return []
    const lista = detalhe.semestres
      .filter((s) => s.disciplinas.length > 0)
      .map((s) => ({
        chave: `s${s.numero}`,
        titulo: `${s.numero}º semestre`,
        subtitulo: `Disciplinas obrigatórias do ${s.numero}º semestre · selecione as ofertadas`,
        disciplinas: s.disciplinas,
      }))
    if (detalhe.optativas.length) {
      lista.push({
        chave: 'optativas',
        titulo: 'Optativas · catálogo completo',
        subtitulo: `${detalhe.optativas.length} ${detalhe.optativas.length === 1 ? 'optativa' : 'optativas'} no catálogo · semestre 99`,
        disciplinas: detalhe.optativas,
      })
    }
    return lista
  }, [detalhe])

  const todas = secoes.flatMap((s) => s.disciplinas)
  const marcadas = todas.filter((d) => linhas[d.id]?.ofertar)
  const obrigatorias = todas.filter((d) => d.tipo === 'OBRIGATORIA')
  const obrigatoriasOfertadas = marcadas.filter((d) => d.tipo === 'OBRIGATORIA').length
  const optativasOfertadas = marcadas.length - obrigatoriasOfertadas
  const incompletas = marcadas.filter((d) => Object.keys(problemasDa(linhas[d.id])).length > 0)
  const periodo = periodos?.find((p) => p.id === periodoId)
  const semestre = periodo?.semestreLetivo ?? ''

  function alterar(id: number, mudanca: Partial<Linha>) {
    setLinhas((atual) => {
      const linha = { ...VAZIA, ...atual[id], ...mudanca }
      // Escrever horário ou professor já marca a disciplina como ofertada
      if (('horario' in mudanca || 'professor' in mudanca) && !('ofertar' in mudanca)) linha.ofertar = true
      return { ...atual, [id]: linha }
    })
    setErrosServidor((atual) => {
      if (!atual[id]) return atual
      const { [id]: _, ...resto } = atual
      return resto
    })
    setSucesso(null)
  }

  function descartar() {
    if (!salvas) return
    setLinhas(linhasDe(salvas))
    setTentouSalvar(false)
    setErrosServidor({})
    setErro(null)
  }

  function trocarFiltro(acao: () => void) {
    if (alterada && !window.confirm('Há alterações não salvas nesta oferta. Trocar mesmo assim?')) return
    acao()
    setSucesso(null)
  }

  async function salvar() {
    if (!periodoId || !fluxoId) return
    setTentouSalvar(true)
    setSucesso(null)
    setErro(null)
    if (incompletas.length > 0) {
      setErro('Complete o horário (ou carga flexível) e o responsável das disciplinas marcadas.')
      return
    }
    const enviadas: DadosOferta[] = marcadas.map((d) => {
      const linha = linhas[d.id]
      const lido = lerHorario(linha.horario)
      return {
        disciplinaId: d.id,
        professor: linha.professor.trim(),
        cargaFlexivel: lido.ok && lido.cargaFlexivel,
        blocos: lido.ok ? lido.blocos : [],
      }
    })
    setEnviando(true)
    try {
      const resposta = await api.salvarOfertas(periodoId, fluxoId, enviadas)
      setSalvas(resposta)
      setLinhas(linhasDe(resposta))
      setTentouSalvar(false)
      setErrosServidor({})
      setSucesso(
        `Oferta de ${resposta.periodo.semestreLetivo} salva: ${resposta.ofertas.length} ${resposta.ofertas.length === 1 ? 'disciplina ofertada' : 'disciplinas ofertadas'}.`,
      )
    } catch (falha) {
      if (falha instanceof ErroApi) {
        // "ofertas[3].professor" → linha da disciplina enviada na posição 3
        const porLinha: Record<number, { horario?: string; professor?: string }> = {}
        for (const d of falha.detalhes) {
          const m = d.campo?.match(/^ofertas\[(\d+)\]\.(\w+)$/)
          const enviada = m ? enviadas[Number(m[1])] : undefined
          if (!enviada) continue
          const campo = m![2] === 'professor' ? 'professor' : 'horario'
          porLinha[enviada.disciplinaId] = { ...porLinha[enviada.disciplinaId], [campo]: d.mensagem }
        }
        setErrosServidor(porLinha)
        setErro(falha.message)
      } else {
        setErro('Não foi possível salvar a oferta')
      }
    } finally {
      setEnviando(false)
    }
  }

  const semPeriodos = periodos !== null && periodos.length === 0

  return (
    <main className="pagina coord">
      <CabecalhoCoordenacao
        curso={curso}
        titulo="Cadastrar oferta do período"
        texto="Marque as disciplinas ofertadas e informe os horários e docentes que orientarão o planejamento dos alunos."
        voltar={{ href: '#/painel', rotulo: 'Painel do coordenador' }}
      />

      {erroCarga && (
        <p className="alerta erro" role="alert">
          {erroCarga}
        </p>
      )}
      {semPeriodos && (
        <div className="coord-vazio">
          <p>
            Nenhum período de matrícula cadastrado para o curso. A oferta é feita por período, e quem cadastra os
            períodos é a administração institucional.
          </p>
        </div>
      )}

      {periodos && !semPeriodos && fluxos && (
        <>
          <div className="coord-cartao coord-filtros">
            <div className="campo">
              <label htmlFor="periodo-oferta">Período de matrícula</label>
              <select
                id="periodo-oferta"
                value={periodoId ?? ''}
                onChange={(e) => trocarFiltro(() => setPeriodoId(Number(e.target.value)))}
              >
                {[...periodos]
                  .sort((a, b) => b.semestreLetivo.localeCompare(a.semestreLetivo))
                  .map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.semestreLetivo}
                      {p.aberto ? ' (aberto)' : ''}
                    </option>
                  ))}
              </select>
            </div>
            <div className="campo coord-filtro-fluxo">
              <label htmlFor="fluxo-oferta">Fluxo acadêmico</label>
              <select
                id="fluxo-oferta"
                value={fluxoId ?? ''}
                onChange={(e) => trocarFiltro(() => setFluxoId(Number(e.target.value)))}
              >
                {fluxos.map((f) => (
                  <option key={f.id} value={f.id}>
                    {curso ? `${curso.codigo} · ${curso.nome} · ` : ''}Matriz {f.nome}
                    {f.rotulo === 'RASCUNHO' ? ' (rascunho)' : ''}
                  </option>
                ))}
              </select>
            </div>
            <div className="coord-estado-oferta">
              <span className="selo coord-acesso">{alterada ? 'Oferta em edição' : 'Oferta salva'}</span>
              <small>{alterada ? 'Alterações ainda não salvas' : 'Nenhuma alteração pendente'}</small>
            </div>
          </div>

          <div className="coord-resumo-oferta">
            <strong>{marcadas.length}</strong>
            <div>
              <h2>
                {marcadas.length === 1 ? 'disciplina ofertada' : 'disciplinas ofertadas'} em {semestre}
              </h2>
              <small>
                {obrigatoriasOfertadas} {obrigatoriasOfertadas === 1 ? 'obrigatória' : 'obrigatórias'} ·{' '}
                {optativasOfertadas} {optativasOfertadas === 1 ? 'optativa' : 'optativas'} ·{' '}
                {obrigatorias.length - obrigatoriasOfertadas} obrigatórias não ofertadas
              </small>
            </div>
            <button type="button" className="botao primario" onClick={salvar} disabled={enviando || !salvas}>
              {enviando ? 'Salvando…' : 'Salvar oferta do período'}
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

          <p className="coord-dica-oferta">
            <Icone nome="info" />
            Horário no formato SEG / QUA · 08:00–10:00. Use “Carga flexível” para atividades sem horário fixo, como
            AACC e extensão. Escrever o horário ou o professor já marca a disciplina como ofertada.
          </p>

          {(!detalhe || !salvas) && !erro && <p className="carregando">Carregando disciplinas…</p>}

          {detalhe &&
            salvas &&
            secoes.map((secao) => (
              <section key={secao.chave} className="coord-secao-oferta">
                <div className="coord-lista-topo">
                  <div>
                    <h2>{secao.titulo}</h2>
                    <small>{secao.subtitulo}</small>
                  </div>
                  <span className="selo coord-acesso">
                    {secao.disciplinas.filter((d) => linhas[d.id]?.ofertar).length} de {secao.disciplinas.length}{' '}
                    ofertadas
                  </span>
                </div>
                <div className="coord-tabela coord-tabela-oferta" role="table" aria-label={secao.titulo}>
                  <div className="coord-tabela-linha cabecalho" role="row">
                    <span role="columnheader">Ofertar</span>
                    <span role="columnheader">Código</span>
                    <span role="columnheader">Disciplina</span>
                    <span role="columnheader">Horário · dias e intervalo</span>
                    <span role="columnheader">Nome do professor</span>
                  </div>
                  {secao.disciplinas.map((d) => (
                    <LinhaOferta
                      key={d.id}
                      disciplina={d}
                      linha={linhas[d.id] ?? VAZIA}
                      aoAlterar={(m) => alterar(d.id, m)}
                      problemas={{
                        ...(tentouSalvar && linhas[d.id]?.ofertar ? problemasDa(linhas[d.id]) : {}),
                        ...errosServidor[d.id],
                      }}
                    />
                  ))}
                </div>
              </section>
            ))}

          {detalhe && salvas && (
            <div className="coord-cartao coord-rodape-oferta">
              <div>
                <h2>Toda a oferta, em um só lugar.</h2>
                <small>
                  {marcadas.length} de {todas.length} disciplinas ofertadas · {obrigatoriasOfertadas}{' '}
                  {obrigatoriasOfertadas === 1 ? 'obrigatória' : 'obrigatórias'} ·{' '}
                  {obrigatorias.length - obrigatoriasOfertadas} não ofertadas
                </small>
                <p className={incompletas.length ? 'coord-situacao atencao' : 'coord-situacao ok'}>
                  <Icone nome={incompletas.length ? 'alerta' : 'ok'} />
                  {incompletas.length
                    ? `${incompletas.length} ${incompletas.length === 1 ? 'disciplina marcada ainda precisa' : 'disciplinas marcadas ainda precisam'} de horário (ou carga flexível) e responsável.`
                    : 'Todas as disciplinas marcadas têm horário (ou carga flexível) e responsável preenchidos.'}
                </p>
              </div>
              <button type="button" className="botao secundario" onClick={descartar} disabled={!alterada || enviando}>
                Cancelar
              </button>
              <button type="button" className="botao primario" onClick={salvar} disabled={enviando}>
                {enviando ? 'Salvando…' : 'Salvar oferta do período'}
              </button>
            </div>
          )}

          <p className="coord-apoio coord-aviso-oferta">
            Ao salvar, a oferta de {semestre} fica disponível para as simulações dos alunos deste fluxo. Nenhuma
            matrícula oficial é realizada.
          </p>
        </>
      )}

      <RodapeCoordenacao />
    </main>
  )
}

function LinhaOferta({
  disciplina: d,
  linha,
  aoAlterar,
  problemas,
}: {
  disciplina: Disciplina
  linha: Linha
  aoAlterar: (m: Partial<Linha>) => void
  problemas: { horario?: string; professor?: string }
}) {
  const idHorario = `horario-${d.id}`
  const idProfessor = `professor-${d.id}`
  return (
    <div className={linha.ofertar ? 'coord-tabela-linha marcada' : 'coord-tabela-linha'} role="row">
      <span role="cell">
        <input
          type="checkbox"
          checked={linha.ofertar}
          onChange={(e) => aoAlterar({ ofertar: e.target.checked })}
          aria-label={`Ofertar ${d.codigo} · ${d.nome}`}
        />
      </span>
      <span role="cell" className="coord-mono coord-codigo">
        {d.codigo}
      </span>
      <span role="cell" className="coord-ponta">
        {d.nome}
        <small>
          {d.creditos} cr · {d.tipo === 'OPTATIVA' ? 'optativa' : 'obrigatória'}
        </small>
      </span>
      <span role="cell" className={problemas.horario ? 'coord-campo-oferta com-erro' : 'coord-campo-oferta'}>
        <input
          id={idHorario}
          value={linha.horario}
          onChange={(e) => aoAlterar({ horario: e.target.value })}
          placeholder="SEG / QUA · 08:00–10:00"
          aria-label={`Horário de ${d.codigo}`}
          aria-invalid={!!problemas.horario}
          aria-describedby={problemas.horario ? `${idHorario}-erro` : undefined}
        />
        {problemas.horario && <small id={`${idHorario}-erro`}>{problemas.horario}</small>}
      </span>
      <span role="cell" className={problemas.professor ? 'coord-campo-oferta com-erro' : 'coord-campo-oferta'}>
        <input
          id={idProfessor}
          value={linha.professor}
          onChange={(e) => aoAlterar({ professor: e.target.value })}
          placeholder="Nome do professor"
          maxLength={255}
          aria-label={`Professor de ${d.codigo}`}
          aria-invalid={!!problemas.professor}
          aria-describedby={problemas.professor ? `${idProfessor}-erro` : undefined}
        />
        {problemas.professor && <small id={`${idProfessor}-erro`}>{problemas.professor}</small>}
      </span>
    </div>
  )
}
