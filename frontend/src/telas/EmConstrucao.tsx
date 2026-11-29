import { DESTINOS, hrefDe, type Destino } from '../navegacao'

/** Lugar reservado de uma tela do aluno que ainda não foi feita (troque pelo componente da task no App.tsx). */
export function EmConstrucao({ destino }: { destino: Destino }) {
  const info = DESTINOS.find((d) => d.id === destino)
  return (
    <main className="pagina estreita">
      <p className="sobretitulo">Em construção · {info?.task}</p>
      <h1>{info?.nome}</h1>
      <p className="texto-apoio">
        Esta tela ainda está sendo desenvolvida. Enquanto isso, você pode acompanhar o seu progresso na{' '}
        <a href={hrefDe('matriz')}>Matriz</a>.
      </p>
    </main>
  )
}
