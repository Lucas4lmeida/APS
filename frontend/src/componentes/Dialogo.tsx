import { useEffect, useId, useRef, type ReactNode } from 'react'

/**
 * Diálogo modal (elemento <dialog> nativo): foco preso, Esc fecha e o fundo fica inerte.
 * Para confirmações (remover, trocar de fluxo) e formulários curtos (renomear).
 */
export function Dialogo({
  titulo,
  aberto,
  aoFechar,
  children,
  acoes,
  largo = false,
}: {
  titulo: string
  aberto: boolean
  aoFechar: () => void
  children?: ReactNode
  /** Botões do rodapé; o primeiro da lista fica à esquerda. */
  acoes: ReactNode
  /** Para conteúdo largo, como um fluxograma. */
  largo?: boolean
}) {
  const ref = useRef<HTMLDialogElement>(null)
  const idTitulo = useId()

  useEffect(() => {
    const dialogo = ref.current
    if (!dialogo) return
    if (aberto && !dialogo.open) dialogo.showModal()
    if (!aberto && dialogo.open) dialogo.close()
  }, [aberto])

  return (
    <dialog
      ref={ref}
      className={largo ? 'dialogo largo' : 'dialogo'}
      aria-labelledby={idTitulo}
      onCancel={(e) => {
        e.preventDefault()
        aoFechar()
      }}
      onClick={(e) => {
        // Clique no fundo (fora da caixa) fecha.
        if (e.target === ref.current) aoFechar()
      }}
    >
      {aberto && (
        <div className="dialogo-caixa">
          <h2 id={idTitulo}>{titulo}</h2>
          {children}
          <div className="dialogo-acoes">{acoes}</div>
        </div>
      )}
    </dialog>
  )
}
