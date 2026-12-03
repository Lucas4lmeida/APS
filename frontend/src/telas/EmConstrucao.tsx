import { DESTINOS, hrefDe, type Destino } from '../navegacao'

/** Tela do aluno ainda não implementada. A task troca este componente pelo dela no App.tsx. */
export function EmConstrucao({ destino }: { destino: Destino }) {
  const info = DESTINOS.find((d) => d.id === destino)
  return (
    <main className="pagina estreita">
      <p className="sobretitulo">Em construção · {info?.task}</p>
      <h1>{info?.nome}</h1>
      <p className="texto-apoio">
        Tela ainda não implementada. <a href={hrefDe('matriz')}>Voltar para a Matriz</a>
      </p>
    </main>
  )
}

/** Painel de gestão (coordenador ou admin) ainda não implementado. */
export function PainelEmConstrucao({ nome, task, usuario }: { nome: string; task: string; usuario: string }) {
  return (
    <main className="pagina estreita">
      <p className="sobretitulo">Em construção · {task}</p>
      <h1>{nome}</h1>
      <p className="texto-apoio">Olá, {usuario}. Tela ainda não implementada.</p>
    </main>
  )
}
