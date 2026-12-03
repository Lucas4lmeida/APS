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
