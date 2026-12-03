import { useCallback, useEffect, useState } from 'react'
import { definirAoExpirar, lerSessao, salvarSessao } from './api'
import type { Sessao } from './tipos'
import { Acesso } from './telas/Acesso'
import { SelecionarFluxo } from './telas/SelecionarFluxo'
import { Matriz } from './telas/Matriz'
import { Topo } from './componentes/Topo'
import { EmConstrucao } from './telas/EmConstrucao'
import { MeusPlanejamentos } from './telas/MeusPlanejamentos'
import { Simulacao } from './telas/Simulacao'
import { Previsao } from './telas/Previsao'
import { useDestino } from './navegacao'

export function App() {
  const [sessao, setSessao] = useState<Sessao | null>(() => lerSessao())
  const [trocandoFluxo, setTrocandoFluxo] = useState(false)
  const destino = useDestino()

  const atualizarSessao = useCallback((nova: Sessao | null) => {
    salvarSessao(nova)
    setSessao(nova)
    setTrocandoFluxo(false)
  }, [])

  useEffect(() => definirAoExpirar(() => atualizarSessao(null)), [atualizarSessao])

  if (!sessao) return <Acesso aoEntrar={atualizarSessao} />

  const sair = () => atualizarSessao(null)
  const { usuario } = sessao

  if (usuario.papel !== 'ALUNO') {
    return (
      <>
        <Topo usuario={usuario} aoSair={sair} mostrarNavegacao={false} />
        <main className="pagina estreita">
          <p className="sobretitulo">Área em construção</p>
          <h1>Olá, {usuario.nome}</h1>
          <p className="texto-apoio">
            Este MVP cobre a jornada do aluno. As telas do coordenador e do admin institucional entram nas próximas
            etapas; a API já reconhece o seu papel.
          </p>
        </main>
      </>
    )
  }

  if (!usuario.fluxoId || trocandoFluxo) {
    return (
      <>
        <Topo usuario={usuario} aoSair={sair} mostrarNavegacao={false} />
        <SelecionarFluxo
          usuario={usuario}
          aoVoltar={usuario.fluxoId ? () => setTrocandoFluxo(false) : undefined}
          aoSelecionar={(fluxoId) => atualizarSessao({ ...sessao, usuario: { ...usuario, fluxoId } })}
        />
      </>
    )
  }

  // Telas do aluno: cada task troca o <EmConstrucao> do seu destino pelo próprio componente.
  let tela
  switch (destino) {
    case 'matriz':
      tela = <Matriz alunoId={usuario.id} aoAlterarFluxo={() => setTrocandoFluxo(true)} />
      break
    case 'planejamentos':
      tela = <MeusPlanejamentos usuario={usuario} />
      break
    case 'simulacao':
      tela = <Simulacao usuario={usuario} />
      break
    case 'previsao':
      tela = <Previsao usuario={usuario} />
      break
    case 'matricula': // T19
    case 'troca-de-fluxo': // T16
      tela = <EmConstrucao destino={destino} />
      break
  }

  return (
    <>
      <Topo usuario={usuario} aoSair={sair} mostrarNavegacao destino={destino} />
      {tela}
    </>
  )
}
