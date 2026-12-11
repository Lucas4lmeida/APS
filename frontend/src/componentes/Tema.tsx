import { useState } from 'react'

// Tema claro (o do protótipo) ou escuro. A escolha fica no navegador; o index.html aplica a guardada
// antes da primeira pintura, para a tela não piscar clara ao abrir no tema escuro.
type Tema = 'claro' | 'escuro'

const CHAVE_TEMA = 'aps.tema'

function temaAtual(): Tema {
  return document.documentElement.dataset.tema === 'escuro' ? 'escuro' : 'claro'
}

function aplicar(tema: Tema) {
  if (tema === 'escuro') document.documentElement.dataset.tema = 'escuro'
  else delete document.documentElement.dataset.tema
  try {
    localStorage.setItem(CHAVE_TEMA, tema)
  } catch {
    // Sem armazenamento (navegação privada restrita): o tema vale só até recarregar.
  }
}

export function BotaoTema() {
  const [tema, setTema] = useState<Tema>(temaAtual)
  const proximo: Tema = tema === 'escuro' ? 'claro' : 'escuro'
  const rotulo = proximo === 'escuro' ? 'Usar tema escuro' : 'Usar tema claro'

  return (
    <button
      type="button"
      className="botao-tema"
      aria-label={rotulo}
      title={rotulo}
      onClick={() => {
        aplicar(proximo)
        setTema(proximo)
      }}
    >
      {tema === 'escuro' ? <IconeSol /> : <IconeLua />}
    </button>
  )
}

function IconeLua() {
  return (
    <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="1.7" aria-hidden>
      <path d="M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z" strokeLinejoin="round" />
    </svg>
  )
}

function IconeSol() {
  return (
    <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="1.7" aria-hidden>
      <circle cx="12" cy="12" r="4" />
      <path
        d="M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"
        strokeLinecap="round"
      />
    </svg>
  )
}
