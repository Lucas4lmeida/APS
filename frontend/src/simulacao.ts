import type { Disciplina, EstadoDisciplina, PeriodoMatricula } from './tipos'

// Regra da simulação (docs/arquitetura.md, seção 5), a mesma de SimulacaoPlanejamento no back-end.
// O front recalcula na hora (HU10) e o back confere de novo ao salvar.

/**
 * Concluídas antes de cada semestre simulado (posição 0 = antes do primeiro): cursadas, cursando e as
 * selecionadas nos semestres anteriores com os pré-requisitos cumpridos. Uma selecionada com pré-requisito
 * pendente não conta, então o aviso passa para as que dependem dela, como no back-end.
 */
export function concluidasPorSemestre(
  estados: Map<number, EstadoDisciplina>,
  selecao: number[][],
  preRequisitos: Map<number, number[]>,
) {
  const concluidas = new Set<number>()
  for (const [id, estado] of estados) {
    if (estado === 'CURSADA' || estado === 'CURSANDO') concluidas.add(id)
  }
  const porSemestre = [new Set(concluidas)]
  for (const ids of selecao) {
    const validas = ids.filter((id) => (preRequisitos.get(id) ?? []).every((r) => concluidas.has(r)))
    for (const id of validas) concluidas.add(id)
    porSemestre.push(new Set(concluidas))
  }
  return porSemestre
}

/** Selecionáveis: não externas, não concluídas e com todos os pré-requisitos concluídos. */
export function disponiveis(disciplinas: Disciplina[], concluidas: Set<number>) {
  return disciplinas.filter(
    (d) => d.tipo !== 'EXTERNA' && !concluidas.has(d.id) && d.preRequisitos.every((r) => concluidas.has(r)),
  )
}

/** O que passa a ficar disponível se as selecionadas do semestre forem concluídas. */
export function liberadas(disciplinas: Disciplina[], concluidas: Set<number>, selecionadas: number[]) {
  const antes = new Set(disponiveis(disciplinas, concluidas).map((d) => d.id))
  const depois = new Set([...concluidas, ...selecionadas])
  return disponiveis(disciplinas, depois).filter((d) => !antes.has(d.id))
}

/** Semestre letivo "AAAA.S" somado de n semestres (2026.2 + 1 = 2027.1). */
export function somarSemestre(semestre: string, n: number) {
  const [ano, periodo] = semestre.split('.').map(Number)
  const indice = ano * 2 + (periodo - 1) + n
  return `${Math.floor(indice / 2)}.${(indice % 2) + 1}`
}

/** Data local "AAAA-MM-DD", no formato das datas dos períodos. */
function dataIso(d: Date) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/**
 * Semestre em que começa um planejamento ainda não salvo: o da próxima matrícula. Mesma regra de
 * FluxoService.primeiroSemestreDoPlanejamento no back-end; ao salvar, vale o do back.
 */
export function primeiroSemestreDoPlano(periodos: PeriodoMatricula[], hoje = new Date()) {
  const dia = dataIso(hoje)
  const porInicio = [...periodos].sort((a, b) => a.dataInicio.localeCompare(b.dataInicio))
  // O aberto hoje ou o próximo a abrir
  const proximo = porInicio.find((p) => p.dataFim >= dia)
  if (proximo) return proximo.semestreLetivo
  // Todos encerrados: o seguinte ao do último
  const ultimo = porInicio[porInicio.length - 1]
  if (ultimo) return somarSemestre(ultimo.semestreLetivo, 1)
  // Sem período: o próximo a começar as aulas (.1 em março, .2 em agosto)
  const mes = hoje.getMonth() + 1
  const ano = hoje.getFullYear()
  return mes <= 2 ? `${ano}.1` : mes <= 7 ? `${ano}.2` : `${ano + 1}.1`
}

// Cores dos semestres planejados (simulação e matrícula); o aluno troca e a escolha fica guardada no navegador.
export const PALETA = ['#3d4f91', '#b0472f', '#1f7a6d', '#8a5a00', '#7a3f8f', '#4f6b1f']
export const NOME_COR: Record<string, string> = {
  '#3d4f91': 'azul',
  '#b0472f': 'vermelha',
  '#1f7a6d': 'verde',
  '#8a5a00': 'mostarda',
  '#7a3f8f': 'roxa',
  '#4f6b1f': 'oliva',
}
export const CHAVE_CORES = 'aps.cores-planejamento'

export function lerCores(): string[] {
  try {
    const lista = JSON.parse(localStorage.getItem(CHAVE_CORES) ?? '[]')
    return Array.isArray(lista) ? lista.filter((c) => PALETA.includes(c)) : []
  } catch {
    return []
  }
}

/** Cor do semestre planejado k (1 = primeiro do planejamento). */
export function corDoSemestre(k: number, cores: string[]) {
  return cores[k - 1] ?? PALETA[(k - 1) % PALETA.length]
}
