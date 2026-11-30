import { useEffect, useState } from 'react'

// Navegação única do aluno (docs/prototipo-figma.md, item D10), pela URL: #/simulacao, #/planejamentos…
// Recarregar a página mantém a tela. Para ligar uma tela nova, troque o <EmConstrucao> dela no App.tsx.

export type Destino = 'matriz' | 'simulacao' | 'matricula' | 'troca-de-fluxo' | 'planejamentos' | 'previsao'

export const DESTINOS: { id: Destino; nome: string; task: string }[] = [
  { id: 'matriz', nome: 'Matriz', task: 'MVP' },
  { id: 'simulacao', nome: 'Simulação', task: 'T12' },
  { id: 'matricula', nome: 'Matrícula do período', task: 'T19' },
  { id: 'troca-de-fluxo', nome: 'Troca de fluxo', task: 'T16' },
  { id: 'planejamentos', nome: 'Meus planejamentos', task: 'T13' },
  { id: 'previsao', nome: 'Previsão de formatura', task: 'T14' },
]

const PADRAO: Destino = 'matriz'

export function hrefDe(destino: Destino) {
  return `#/${destino}`
}

export function lerDestino(): Destino {
  const id = window.location.hash.replace(/^#\/?/, '').split(/[/?]/)[0]
  return DESTINOS.some((d) => d.id === id) ? (id as Destino) : PADRAO
}

export function irPara(destino: Destino) {
  window.location.hash = hrefDe(destino)
}

/** Destino atual, atualizado quando a URL muda (clique na navegação, voltar e avançar do navegador). */
export function useDestino(): Destino {
  const [destino, setDestino] = useState<Destino>(lerDestino)
  useEffect(() => {
    const aoMudar = () => {
      setDestino(lerDestino())
      window.scrollTo(0, 0)
    }
    window.addEventListener('hashchange', aoMudar)
    return () => window.removeEventListener('hashchange', aoMudar)
  }, [])
  return destino
}
