import type { Disciplina, EstadoDisciplina } from './tipos'

// Regra da simulação (docs/arquitetura.md, seção 5), a mesma de SimulacaoPlanejamento no back-end.
// O front recalcula na hora (HU10) e o back confere de novo ao salvar.

/** Concluídas antes do semestre simulado k (1 = primeiro): cursadas, cursando e selecionadas em 1..k−1. */
export function concluidasAntesDe(k: number, estados: Map<number, EstadoDisciplina>, selecao: number[][]) {
  const concluidas = new Set<number>()
  for (const [id, estado] of estados) {
    if (estado === 'CURSADA' || estado === 'CURSANDO') concluidas.add(id)
  }
  for (let i = 0; i < k - 1 && i < selecao.length; i++) {
    for (const id of selecao[i]) concluidas.add(id)
  }
  return concluidas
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

/**
 * Semestre letivo atual, para um planejamento ainda não salvo. Mesma regra de
 * FluxoService.semestreLetivoAtual no back-end (janeiro a junho = .1); ao salvar, vale o do back.
 */
export function semestreLetivoAtual(hoje = new Date()) {
  return `${hoje.getFullYear()}.${hoje.getMonth() < 6 ? 1 : 2}`
}
