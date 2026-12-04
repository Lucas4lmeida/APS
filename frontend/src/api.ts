import type {
  AvisoFluxo,
  Coordenador,
  Curso,
  DadosCoordenador,
  DadosCurso,
  DadosDisciplina,
  DadosImportacao,
  DadosNovoFluxo,
  DadosOferta,
  DadosPeriodo,
  DetalheErro,
  DisciplinaDetalhe,
  Equivalencia,
  FluxoDetalhe,
  Fluxograma,
  FluxoResumo,
  OfertasDoPeriodo,
  AtualizarPlanejamento,
  CriarPlanejamento,
  PlanejamentoDetalhe,
  PrevisaoFormatura,
  PlanejamentoResumo,
  PaginaEquivalencias,
  PeriodoMatricula,
  PreviaImportacao,
  Sessao,
  PlanejamentoFluxograma,
  HorarioIndisponivel,
  DadosHorario,
  ConflitosPlanejamento,
  SimulacaoTroca,
  Situacao,
} from './tipos'

const BASE = '/api'
const CHAVE_SESSAO = 'aps.sessao'

/** Erro no formato único da API: { "erro": "...", "detalhes": [...] } (arquitetura, seção 4.6). */
export class ErroApi extends Error {
  readonly status: number
  readonly detalhes: DetalheErro[]

  constructor(status: number, mensagem: string, detalhes: DetalheErro[] = []) {
    super(mensagem)
    this.status = status
    this.detalhes = detalhes
  }

  /** Mensagem do primeiro detalhe ligado ao campo, se houver. */
  doCampo(campo: string): string | undefined {
    return this.detalhes.find((d) => d.campo === campo)?.mensagem
  }
}

export function lerSessao(): Sessao | null {
  const texto = localStorage.getItem(CHAVE_SESSAO)
  if (!texto) return null
  try {
    const sessao = JSON.parse(texto) as Sessao
    if (new Date(sessao.expiraEm).getTime() <= Date.now()) {
      localStorage.removeItem(CHAVE_SESSAO)
      return null
    }
    return sessao
  } catch {
    localStorage.removeItem(CHAVE_SESSAO)
    return null
  }
}

export function salvarSessao(sessao: Sessao | null) {
  if (sessao) localStorage.setItem(CHAVE_SESSAO, JSON.stringify(sessao))
  else localStorage.removeItem(CHAVE_SESSAO)
}

let aoExpirar: () => void = () => {}

/** Chamado quando a API responde 401 (token vencido ou inválido). */
export function definirAoExpirar(callback: () => void) {
  aoExpirar = callback
}

async function requisicao<T>(metodo: string, caminho: string, corpo?: unknown): Promise<T> {
  const cabecalhos: Record<string, string> = { Accept: 'application/json' }
  // FormData (envio de arquivo): o navegador monta o multipart/form-data com o boundary
  const formulario = corpo instanceof FormData
  if (corpo !== undefined && !formulario) cabecalhos['Content-Type'] = 'application/json'
  const sessao = lerSessao()
  if (sessao) cabecalhos.Authorization = `Bearer ${sessao.token}`

  let resposta: Response
  try {
    resposta = await fetch(BASE + caminho, {
      method: metodo,
      headers: cabecalhos,
      body: corpo === undefined ? undefined : formulario ? corpo : JSON.stringify(corpo),
    })
  } catch {
    throw new ErroApi(0, 'Não foi possível falar com o servidor. Confira se o back-end está rodando.')
  }

  if (resposta.status === 204) return undefined as T
  const texto = await resposta.text()
  const dados = texto ? safeJson(texto) : undefined

  if (!resposta.ok) {
    const erro = dados as { erro?: string; detalhes?: DetalheErro[] } | undefined
    if (resposta.status === 401 && sessao) aoExpirar()
    throw new ErroApi(
      resposta.status,
      erro?.erro ?? `Erro ${resposta.status} ao chamar a API`,
      erro?.detalhes ?? [],
    )
  }
  return dados as T
}

function safeJson(texto: string): unknown {
  try {
    return JSON.parse(texto)
  } catch {
    return undefined
  }
}

export const api = {
  login: (login: string, senha: string) => requisicao<Sessao>('POST', '/auth/login', { login, senha }),
  registrar: (dados: { matricula: string; nome: string; email: string; senha: string }) =>
    requisicao<Sessao>('POST', '/auth/registro', dados),
  cursos: () => requisicao<Curso[]>('GET', '/cursos'),
  fluxos: (cursoId: number) => requisicao<FluxoResumo[]>('GET', `/cursos/${cursoId}/fluxos`),
  selecionarFluxo: (alunoId: number, fluxoId: number) =>
    requisicao<{ id: number; fluxoId: number }>('PUT', `/alunos/${alunoId}/fluxo`, { fluxoId }),
  fluxograma: (alunoId: number) => requisicao<Fluxograma>('GET', `/alunos/${alunoId}/fluxograma`),
  simularTroca: (alunoId: number, fluxoId: number) =>
    requisicao<SimulacaoTroca>('GET', `/alunos/${alunoId}/fluxos/${fluxoId}/simulacao`),
  confirmarTroca: (alunoId: number, fluxoId: number) =>
    requisicao<{ id: number; fluxoId: number }>('PUT', `/alunos/${alunoId}/fluxo`, { fluxoId, confirmarTroca: true }),
  disciplina: (disciplinaId: number) => requisicao<DisciplinaDetalhe>('GET', `/disciplinas/${disciplinaId}`),
  marcar: (alunoId: number, disciplinaId: number, situacao: Situacao) =>
    requisicao<unknown>('PUT', `/alunos/${alunoId}/disciplinas/${disciplinaId}`, { situacao }),
  desmarcar: (alunoId: number, disciplinaId: number) =>
    requisicao<void>('DELETE', `/alunos/${alunoId}/disciplinas/${disciplinaId}`),
  planejamentos: (alunoId: number) =>
    requisicao<PlanejamentoResumo[]>('GET', `/alunos/${alunoId}/planejamentos`),
  planejamento: (planejamentoId: number) =>
    requisicao<PlanejamentoDetalhe>('GET', `/planejamentos/${planejamentoId}`),
  previsao: (planejamentoId: number) =>
    requisicao<PrevisaoFormatura>('GET', `/planejamentos/${planejamentoId}/previsao`),
  criarPlanejamento: (alunoId: number, dados: CriarPlanejamento) =>
    requisicao<PlanejamentoDetalhe>('POST', `/alunos/${alunoId}/planejamentos`, dados),
  atualizarPlanejamento: (planejamentoId: number, dados: AtualizarPlanejamento) =>
    requisicao<PlanejamentoDetalhe>('PUT', `/planejamentos/${planejamentoId}`, dados),
  removerPlanejamento: (planejamentoId: number) =>
    requisicao<void>('DELETE', `/planejamentos/${planejamentoId}`),
  fluxogramaDoPlanejamento: (planejamentoId: number) =>
    requisicao<PlanejamentoFluxograma>('GET', `/planejamentos/${planejamentoId}/fluxograma`),
  horariosIndisponiveis: (alunoId: number) =>
    requisicao<HorarioIndisponivel[]>('GET', `/alunos/${alunoId}/horarios-indisponiveis`),
  cadastrarHorario: (alunoId: number, dados: DadosHorario) =>
    requisicao<HorarioIndisponivel>('POST', `/alunos/${alunoId}/horarios-indisponiveis`, dados),
  atualizarHorario: (horarioId: number, dados: DadosHorario) =>
    requisicao<HorarioIndisponivel>('PUT', `/horarios-indisponiveis/${horarioId}`, dados),
  removerHorario: (horarioId: number) => requisicao<void>('DELETE', `/horarios-indisponiveis/${horarioId}`),
  conflitos: (planejamentoId: number, periodoId: number) =>
    requisicao<ConflitosPlanejamento>('GET', `/planejamentos/${planejamentoId}/conflitos?periodoId=${periodoId}`),

  // Admin institucional (HU01, HU02)
  criarCurso: (dados: DadosCurso) => requisicao<Curso>('POST', '/cursos', dados),
  atualizarCurso: (cursoId: number, dados: DadosCurso) => requisicao<Curso>('PUT', `/cursos/${cursoId}`, dados),
  removerCurso: (cursoId: number) => requisicao<void>('DELETE', `/cursos/${cursoId}`),
  coordenadores: (cursoId: number) => requisicao<Coordenador[]>('GET', `/cursos/${cursoId}/coordenadores`),
  cadastrarCoordenador: (cursoId: number, dados: DadosCoordenador) =>
    requisicao<Coordenador>('POST', `/cursos/${cursoId}/coordenadores`, dados),
  periodos: (cursoId: number) => requisicao<PeriodoMatricula[]>('GET', `/cursos/${cursoId}/periodos-matricula`),
  criarPeriodo: (cursoId: number, dados: DadosPeriodo) =>
    requisicao<PeriodoMatricula>('POST', `/cursos/${cursoId}/periodos-matricula`, dados),
  atualizarPeriodo: (periodoId: number, dados: DadosPeriodo) =>
    requisicao<PeriodoMatricula>('PUT', `/periodos-matricula/${periodoId}`, dados),
  removerPeriodo: (periodoId: number) => requisicao<void>('DELETE', `/periodos-matricula/${periodoId}`),

  // Coordenação do curso (HU03)
  criarFluxo: (cursoId: number, dados: DadosNovoFluxo) =>
    requisicao<FluxoDetalhe>('POST', `/cursos/${cursoId}/fluxos`, dados),
  validarCsv: (cursoId: number, arquivo: File) =>
    requisicao<PreviaImportacao>('POST', `/cursos/${cursoId}/fluxos/importacao/validacao`, comArquivo(arquivo)),
  importarFluxo: (cursoId: number, dados: DadosImportacao, arquivo: File) =>
    requisicao<FluxoDetalhe>('POST', `/cursos/${cursoId}/fluxos/importacao`, comArquivo(arquivo, dados)),

  // Equivalências (HU04)
  fluxo: (fluxoId: number) => requisicao<FluxoDetalhe>('GET', `/fluxos/${fluxoId}`),
  equivalenciasEntre: (fluxoId: number, outroFluxo: number, busca: string, pagina: number, tamanho: number) =>
    requisicao<PaginaEquivalencias>(
      'GET',
      `/fluxos/${fluxoId}/equivalencias?${new URLSearchParams({
        outroFluxo: String(outroFluxo),
        busca,
        pagina: String(pagina),
        tamanho: String(tamanho),
      })}`,
    ),
  equivalenciasDa: (disciplinaId: number) =>
    requisicao<Equivalencia[]>('GET', `/disciplinas/${disciplinaId}/equivalencias`),
  cadastrarEquivalencia: (disciplinaId: number, equivalenteId: number) =>
    requisicao<Equivalencia>('POST', `/disciplinas/${disciplinaId}/equivalencias`, { equivalenteId }),
  alterarEquivalencia: (disciplinaId: number, equivalenteId: number, novoPar: { disciplinaId: number; equivalenteId: number }) =>
    requisicao<Equivalencia>('PUT', `/disciplinas/${disciplinaId}/equivalencias/${equivalenteId}`, novoPar),
  removerEquivalencia: (disciplinaId: number, equivalenteId: number) =>
    requisicao<void>('DELETE', `/disciplinas/${disciplinaId}/equivalencias/${equivalenteId}`),

  // Editor de fluxo (HU20): toda alteração devolve o fluxo completo
  alterarDadosFluxo: (fluxoId: number, dados: { nome: string; vigenciaInicio: string; creditosOptativosExigidos: number }) =>
    requisicao<FluxoDetalhe>('PUT', `/fluxos/${fluxoId}`, dados),
  avisos: (fluxoId: number) => requisicao<AvisoFluxo[]>('GET', `/fluxos/${fluxoId}/avisos`),
  publicarFluxo: (fluxoId: number) => requisicao<FluxoDetalhe>('POST', `/fluxos/${fluxoId}/publicacao`),
  adicionarSemestre: (fluxoId: number, titulo?: string | null) =>
    requisicao<FluxoDetalhe>('POST', `/fluxos/${fluxoId}/semestres`, { titulo: titulo ?? null }),
  renomearSemestre: (fluxoId: number, numero: number, titulo: string | null) =>
    requisicao<FluxoDetalhe>('PUT', `/fluxos/${fluxoId}/semestres/${numero}`, { titulo }),
  removerSemestre: (fluxoId: number, numero: number) =>
    requisicao<FluxoDetalhe>('DELETE', `/fluxos/${fluxoId}/semestres/${numero}`),
  adicionarDisciplina: (fluxoId: number, dados: DadosDisciplina) =>
    requisicao<FluxoDetalhe>('POST', `/fluxos/${fluxoId}/disciplinas`, dados),
  editarDisciplina: (disciplinaId: number, dados: DadosDisciplina) =>
    requisicao<FluxoDetalhe>('PUT', `/disciplinas/${disciplinaId}`, dados),
  removerDisciplina: (disciplinaId: number) => requisicao<FluxoDetalhe>('DELETE', `/disciplinas/${disciplinaId}`),
  /** Desfaz a remoção: mesmo id, com pré-requisitos, equivalências, ofertas e planejamentos. */
  restaurarDisciplina: (disciplinaId: number) =>
    requisicao<FluxoDetalhe>('POST', `/disciplinas/${disciplinaId}/restauracao`),

  // Oferta do período (HU05)
  ofertas: (periodoId: number, fluxoId: number) =>
    requisicao<OfertasDoPeriodo>('GET', `/periodos-matricula/${periodoId}/fluxos/${fluxoId}/ofertas`),
  salvarOfertas: (periodoId: number, fluxoId: number, ofertas: DadosOferta[]) =>
    requisicao<OfertasDoPeriodo>('PUT', `/periodos-matricula/${periodoId}/fluxos/${fluxoId}/ofertas`, { ofertas }),
}

/** Corpo multipart: o arquivo na parte "arquivo" e os demais campos como texto. */
function comArquivo(arquivo: File, campos: object = {}) {
  const corpo = new FormData()
  corpo.append('arquivo', arquivo)
  for (const [nome, valor] of Object.entries(campos)) {
    if (valor !== undefined && valor !== null) corpo.append(nome, String(valor))
  }
  return corpo
}
