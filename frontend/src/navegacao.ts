import { useEffect, useState } from 'react'

// Navegação única do aluno (docs/prototipo-figma.md, item D10), pela URL: #/simulacao, #/planejamentos…
// Recarregar a página mantém a tela. Para ligar uma tela nova, troque o <EmConstrucao> dela no App.tsx.

export type Destino =
  'matriz' | 'simulacao' | 'matricula' | 'troca-de-fluxo' | 'planejamentos' | 'previsao' | 'horarios-indisponiveis'

export const DESTINOS: { id: Destino; nome: string; task: string }[] = [
  { id: 'matriz', nome: 'Matriz', task: 'MVP' },
  { id: 'simulacao', nome: 'Simulação', task: 'T12' },
  { id: 'matricula', nome: 'Matrícula do período', task: 'T19' },
  { id: 'troca-de-fluxo', nome: 'Troca de fluxo', task: 'T16' },
  { id: 'planejamentos', nome: 'Meus planejamentos', task: 'T13' },
  { id: 'previsao', nome: 'Previsão de formatura', task: 'T14' },
]

// Fora da barra do topo (D10 tem 6 destinos); chega-se pela Matrícula do período.
const OUTRAS_TELAS: Destino[] = ['horarios-indisponiveis']

const PADRAO: Destino = 'matriz'

export function hrefDe(destino: Destino) {
  return `#/${destino}`
}

export function lerDestino(): Destino {
  const id = window.location.hash.replace(/^#\/?/, '').split(/[/?]/)[0]
  return DESTINOS.some((d) => d.id === id) || OUTRAS_TELAS.includes(id as Destino) ? (id as Destino) : PADRAO
}

export function irPara(destino: Destino) {
  window.location.hash = hrefDe(destino)
}

/** Destino atual, atualizado quando a URL muda (clique na navegação, voltar e avançar do navegador). */
export function useDestino(): Destino {
  return useLeituraDoHash(lerDestino)
}

// Área do admin institucional (Figma: Admin · Cursos, Coordenadores do curso, Períodos de matrícula)

// 'painel' abre a área da coordenação, em que o admin age em qualquer curso (HU01).
export type DestinoAdmin = 'cursos' | 'coordenadores' | 'periodos' | 'painel'

export const DESTINOS_ADMIN: { id: DestinoAdmin; nome: string }[] = [
  { id: 'cursos', nome: 'Cursos' },
  { id: 'coordenadores', nome: 'Coordenadores' },
  { id: 'periodos', nome: 'Períodos' },
  { id: 'painel', nome: 'Coordenação' },
]

export function lerDestinoAdmin(): DestinoAdmin {
  const id = window.location.hash.replace(/^#\/?/, '').split(/[/?]/)[0]
  return DESTINOS_ADMIN.some((d) => d.id === id) ? (id as DestinoAdmin) : 'cursos'
}

export function useDestinoAdmin(): DestinoAdmin {
  return useLeituraDoHash(lerDestinoAdmin)
}

// Área da coordenação (Figma: Painel do coordenador, Novo fluxo, Importar de uma planilha)

export type DestinoCoordenador = 'painel' | 'fluxos' | 'equivalencias' | 'ofertas'

export const DESTINOS_COORDENADOR: { id: DestinoCoordenador; nome: string }[] = [
  { id: 'painel', nome: 'Painel' },
  { id: 'fluxos', nome: 'Fluxos' },
  { id: 'equivalencias', nome: 'Equivalências' },
  { id: 'ofertas', nome: 'Ofertas' },
]

export function lerDestinoCoordenador(): DestinoCoordenador {
  const id = window.location.hash.replace(/^#\/?/, '').split(/[/?]/)[0]
  return DESTINOS_COORDENADOR.some((d) => d.id === id) ? (id as DestinoCoordenador) : 'painel'
}

export function useDestinoCoordenador(): DestinoCoordenador {
  return useLeituraDoHash(lerDestinoCoordenador)
}

/** Caminho do hash sem os parâmetros: "#/fluxos/importar?nome=x" → "fluxos/importar". */
export function lerCaminho(): string {
  return window.location.hash.replace(/^#\/?/, '').split('?')[0]
}

export function useCaminho(): string {
  return useLeituraDoHash(lerCaminho)
}

/** Parâmetro depois do "?" no hash, por exemplo o curso em #/coordenadores?curso=3. */
export function lerParametro(nome: string): string | null {
  return new URLSearchParams(window.location.hash.split('?')[1] ?? '').get(nome)
}

function useLeituraDoHash<T>(ler: () => T): T {
  const [valor, setValor] = useState<T>(ler)
  useEffect(() => {
    const aoMudar = () => {
      setValor(ler())
      window.scrollTo(0, 0)
    }
    window.addEventListener('hashchange', aoMudar)
    return () => window.removeEventListener('hashchange', aoMudar)
  }, [ler])
  return valor
}
