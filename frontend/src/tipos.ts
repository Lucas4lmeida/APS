// Formatos da API (backend/src/main/java/br/aps/fluxograma/dto e docs/arquitetura.md, seção 4).

export type Papel = 'ALUNO' | 'COORDENADOR' | 'ADMIN_INSTITUCIONAL'
export type EstadoDisciplina = 'CURSADA' | 'CURSANDO' | 'DISPONIVEL' | 'BLOQUEADA'
export type Situacao = 'CURSADA' | 'CURSANDO'
export type TipoDisciplina = 'OBRIGATORIA' | 'OPTATIVA' | 'EXTERNA'
export type RotuloFluxo = 'RASCUNHO' | 'PREVIA' | 'VIGENTE' | 'EM_ACOMPANHAMENTO'

export interface Usuario {
  id: number
  nome: string
  email: string
  papel: Papel
  matricula?: string
  fluxoId?: number
  cursoId?: number
}

export interface Sessao {
  token: string
  tipo: string
  expiraEm: string
  usuario: Usuario
}

export interface Curso {
  id: number
  codigo: string
  nome: string
}

export interface FluxoResumo {
  id: number
  cursoId: number
  nome: string
  vigenciaInicio: string
  status: 'RASCUNHO' | 'PUBLICADO'
  rotulo: RotuloFluxo
  quantidadeSemestres: number
  quantidadeObrigatorias: number
  quantidadeOptativas: number
  creditosObrigatorios: number
  creditosOptativosExigidos: number
  totalCreditosExigidos: number
  /** Instantes ISO-8601. */
  criadoEm: string
  atualizadoEm: string
  /** Fluxo do qual este foi duplicado (HU03). */
  fluxoBaseNome?: string
}

export interface Disciplina {
  id: number
  codigo: string
  nome: string
  creditos: number
  cargaHoraria: number
  tipo: TipoDisciplina
  semestre: number | null
  ordem: number
  pendente: boolean
  preRequisitos: number[]
  libera: number[]
  estado?: EstadoDisciplina
}

export interface Semestre {
  numero: number
  titulo: string | null
  disciplinas: Disciplina[]
}

export interface FluxoDetalhe {
  id: number
  curso: Curso
  nome: string
  vigenciaInicio: string
  status: 'RASCUNHO' | 'PUBLICADO'
  rotulo: RotuloFluxo
  creditosObrigatorios: number
  creditosOptativosExigidos: number
  totalCreditosExigidos: number
  semestres: Semestre[]
  optativas: Disciplina[]
  externas: Disciplina[]
}

export interface ResumoProgresso {
  percentualConcluido: number
  cursadas: number
  cursando: number
  disponiveis: number
  bloqueadas: number
  obrigatoriasTotal: number
  obrigatoriasCursadas: number
  creditosConcluidos: number
  totalCreditosExigidos: number
  cargaHorariaConcluida: number
  creditosOptativosCursados: number
  creditosOptativosCursando: number
  creditosOptativosExigidos: number
  creditosOptativosFaltantes: number
}

export interface Fluxograma {
  aluno: { id: number; nome: string; matricula: string; fluxoId: number | null }
  fluxo: FluxoDetalhe
  resumo: ResumoProgresso
}

export interface ItemCadeia {
  id: number
  codigo: string
  nome: string
  tipo: TipoDisciplina
  semestre?: number
  nivel: number
  estado?: EstadoDisciplina
}

export interface DisciplinaDetalhe {
  disciplina: Disciplina
  fluxoId: number
  fluxoNome: string
  cadeiaAntes: ItemCadeia[]
  cadeiaDepois: ItemCadeia[]
}

export interface DetalheErro {
  linha?: number
  campo?: string
  mensagem?: string
}

// Planejamentos (HU10, HU11, HU15): backend/src/main/java/br/aps/fluxograma/dto/PlanejamentoDtos.java

export interface TotaisPlanejamento {
  totalCreditosExigidos: number
  creditosConcluidos: number
  creditosCursando: number
  creditosPlanejados: number
  /** Total exigido − (concluídos + cursando + planejados). */
  creditosPendentes: number
  creditosOptativosExigidos: number
  creditosOptativosConcluidos: number
  creditosOptativosCursando: number
  creditosOptativosPlanejados: number
  creditosOptativosFaltantes: number
}

export interface PlanejamentoResumo {
  id: number
  nome: string
  principal: boolean
  fluxoId: number
  fluxoNome: string
  semestreInicial: string
  /** Nulo quando não há disciplina planejada. */
  conclusaoPrevista: string | null
  quantidadeSemestres: number
  quantidadeDisciplinas: number
  totais: TotaisPlanejamento
  /** Falso quando alguma seleção salva deixou de valer (ex.: disciplina marcada como cursada depois). */
  valido: boolean
  criadoEm: string
  atualizadoEm: string
}

export interface AtualizarPlanejamento {
  nome?: string
  principal?: boolean
  semestres?: { disciplinas: number[] }[]
  /** "Confirmar seleção" (HU16): o back recusa com 409 se houver conflito de horário. */
  confirmarSelecao?: boolean
  periodoId?: number
}

/** Coordenador de um curso (HU01). */
export interface Coordenador {
  id: number
  nome: string
  email: string
  cursoId: number
}

/** Período de matrícula de um curso (HU02). Datas no formato AAAA-MM-DD, inclusivas. */
export interface PeriodoMatricula {
  id: number
  cursoId: number
  semestreLetivo: string
  dataInicio: string
  dataFim: string
  aberto: boolean
}

export interface DadosCurso {
  codigo: string
  nome: string
}

export interface DadosCoordenador {
  nome: string
  email: string
  senha: string
}

export interface DadosPeriodo {
  semestreLetivo: string
  dataInicio: string
  dataFim: string
}

/** Novo fluxo do zero ou duplicando baseFluxoId (HU03). */
export interface DadosNovoFluxo {
  nome: string
  vigenciaInicio: string
  quantidadeSemestres: number
  creditosOptativosExigidos: number
  baseFluxoId?: number
}

/** Campos enviados junto com o CSV; os semestres vêm do arquivo. */
export interface DadosImportacao {
  nome: string
  vigenciaInicio: string
  quantidadeSemestres?: number
  creditosOptativosExigidos: number
}

/** Disciplina lida do CSV. Semestre 99 = optativa; pré-requisito externo vem com o prefixo "EXT:". */
export interface LinhaPrevia {
  linha: number
  codigo: string
  nome: string
  semestre: number
  creditos: number
  cargaHoraria: number
  preRequisitos: string[]
  optativa: boolean
}

/** Validação do CSV sem gravar: erros impedem a importação; avisos viram pendências no editor. */
export interface PreviaImportacao {
  totalLinhas: number
  linhasValidas: number
  linhasComErro: number
  linhasComAviso: number
  podeImportar: boolean
  disciplinas: LinhaPrevia[]
  erros: DetalheErro[]
  avisos: DetalheErro[]
}

/** Uma ponta de uma equivalência, com o fluxo a que pertence (HU04). */
export interface DisciplinaEquivalencia {
  id: number
  codigo: string
  nome: string
  creditos: number
  cargaHoraria: number
  tipo: TipoDisciplina
  semestre: number | null
  fluxoId: number
  fluxoNome: string
}

/** Par simétrico: `disciplina` é a ponta do fluxo (ou da disciplina) consultado. */
export interface Equivalencia {
  disciplina: DisciplinaEquivalencia
  equivalente: DisciplinaEquivalencia
}

export interface PaginaEquivalencias {
  itens: Equivalencia[]
  total: number
  /** Começa em 0. */
  pagina: number
  tamanho: number
  totalPaginas: number
}

// Oferta do período (HU05)

export type DiaSemana = 'SEG' | 'TER' | 'QUA' | 'QUI' | 'SEX' | 'SAB' | 'DOM'

/** Horas no formato HH:mm. */
export interface BlocoHorario {
  dia: DiaSemana
  horaInicio: string
  horaFim: string
}

export interface Oferta {
  disciplinaId: number
  codigo: string
  nome: string
  creditos: number
  tipo: TipoDisciplina
  semestre: number | null
  professor: string
  cargaFlexivel: boolean
  blocos: BlocoHorario[]
}

export interface OfertasDoPeriodo {
  periodo: { id: number; semestreLetivo: string; dataInicio: string; dataFim: string; aberto: boolean }
  fluxoId: number
  fluxoNome: string
  ofertas: Oferta[]
}

/** Uma disciplina ofertada no PUT; com carga flexível, sem blocos. */
export interface DadosOferta {
  disciplinaId: number
  professor: string
  cargaFlexivel: boolean
  blocos: BlocoHorario[]
}

// Editor de fluxo (HU20)

/** Disciplina enviada ao editor. Obrigatória tem semestre; optativa e externa, não. */
export interface DadosDisciplina {
  codigo: string
  nome: string
  creditos: number
  cargaHoraria: number
  tipo: TipoDisciplina
  semestre: number | null
  /** Lugar na linha do semestre (ou no catálogo), a partir de 0; ausente = fim ou onde já está. */
  posicao?: number | null
  preRequisitos: number[]
  /** Pré-requisito externo vindo do CSV: false confirma; true volta a pendente (descartar). */
  pendente?: boolean
}

export type TipoAviso = 'PRE_REQUISITO_FORA_DE_ORDEM' | 'EXTERNA_PENDENTE' | 'SEM_DISCIPLINAS'

export interface AvisoFluxo {
  tipo: TipoAviso
  disciplinaId: number | null
  codigo: string | null
  preRequisitoId: number | null
  mensagem: string
}

// Matrícula do período (HU14 a HU17)

/** Semestre simulado no fluxograma do planejamento: ids de disciplinas do fluxo. */
export interface SemestreSimulado {
  numero: number
  semestreLetivo: string
  disponiveis: number[]
  selecionadas: number[]
  liberadas: number[]
  creditos: number
  creditosOptativos: number
}

export interface PlanejamentoFluxograma {
  planejamento: PlanejamentoResumo
  fluxo: FluxoDetalhe
  semestres: SemestreSimulado[]
  disponiveisAoFinal: number[]
  obrigatoriasPendentes: number[]
}

/** Horário em que o aluno não pode ter aula (HU17). */
export interface HorarioIndisponivel {
  id: number
  dia: DiaSemana
  horaInicio: string
  horaFim: string
}

/** Dia, início e fim; o mesmo corpo serve para cadastrar e editar. */
export type DadosHorario = Omit<HorarioIndisponivel, 'id'>

// Conflitos do semestre que cai no período (HU16, HU17): backend/.../dto/ConflitoDtos.java
export interface ConflitoHorario {
  tipo: 'ENTRE_DISCIPLINAS' | 'HORARIO_INDISPONIVEL'
  disciplinas: { id: number; codigo: string; nome: string }[]
  horarioIndisponivelId: number | null
  dia: DiaSemana
  horaInicio: string
  horaFim: string
  mensagem: string
}

export interface ConflitosPlanejamento {
  planejamentoId: number
  periodoId: number
  semestreLetivo: string
  periodoAberto: boolean
  semestreSimulado: number | null
  conflitos: ConflitoHorario[]
}

export interface DisciplinaPlanejada {
  id: number
  codigo: string
  nome: string
  creditos: number
  tipo: TipoDisciplina
  semestre: number | null
}

export interface SemestrePlanejado {
  numero: number
  semestreLetivo: string
  disciplinas: DisciplinaPlanejada[]
  creditos: number
  creditosOptativos: number
}

export type MotivoProblema = 'JA_CURSADA' | 'JA_CURSANDO' | 'EXTERNA' | 'REPETIDA' | 'PRE_REQUISITOS_PENDENTES'

/** Seleção salva que deixou de valer. Não vem em `semestres`. */
export interface ProblemaPlanejamento {
  semestre: number
  disciplinaId: number
  codigo: string
  motivo: MotivoProblema
  preRequisitosPendentes: string[]
  mensagem: string
}

export interface PlanejamentoDetalhe {
  planejamento: PlanejamentoResumo
  semestres: SemestrePlanejado[]
  problemas: ProblemaPlanejamento[]
}

export interface CriarPlanejamento {
  nome: string
  principal?: boolean
  semestres: { disciplinas: number[] }[]
  /** HU12: montar num fluxo simulado; sem ele, o fluxo atual do aluno. */
  fluxoId?: number
}

export interface SemestrePrevisao {
  semestreLetivo: string
  situacao: 'CONCLUIDO' | 'PLANEJADO'
  quantidadeDisciplinas: number
  creditos: number
}

/** GET /planejamentos/{id}/previsao (HU21). */
export interface PrevisaoFormatura {
  planejamento: PlanejamentoResumo
  /** Nulo quando não há disciplina planejada. */
  conclusaoPrevista: string | null
  duracaoSemestres: number
  quantidadeDisciplinas: number
  semestres: SemestrePrevisao[]
  totais: TotaisPlanejamento
  completo: boolean
  obrigatoriasPendentes: DisciplinaPlanejada[]
}

// Troca de fluxo (HU12, HU13): backend/src/main/java/br/aps/fluxograma/dto/TrocaFluxoDtos.java

export interface DisciplinaTroca {
  id: number
  codigo: string
  nome: string
  creditos: number
  tipo: TipoDisciplina
  semestre: number | null
}

/** Disciplina do fluxo simulado que o aluno já cumpre; `porEquivalencia` falso = externa, pelo código. */
export interface Aproveitada {
  disciplina: DisciplinaTroca
  situacao: Situacao
  porEquivalencia: boolean
  origens: DisciplinaTroca[]
}

export interface SimulacaoTroca {
  fluxoAtual: { id: number; nome: string; vigenciaInicio: string; rotulo: RotuloFluxo }
  fluxoSimulado: FluxoDetalhe
  resumo: ResumoProgresso
  aproveitadas: Aproveitada[]
  pendentes: DisciplinaTroca[]
  /** Marcadas no fluxo atual que não vão junto na troca. */
  semEquivalencia: { disciplina: DisciplinaTroca; situacao: Situacao }[]
}
