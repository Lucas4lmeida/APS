import { useCallback, useEffect, useState } from 'react'
import { definirAoExpirar, lerSessao, salvarSessao } from './api'
import type { Sessao, Usuario } from './tipos'
import { Acesso } from './telas/Acesso'
import { SelecionarFluxo } from './telas/SelecionarFluxo'
import { Matriz } from './telas/Matriz'
import { Topo } from './componentes/Topo'
import { MeusPlanejamentos } from './telas/MeusPlanejamentos'
import { Simulacao } from './telas/Simulacao'
import { Previsao } from './telas/Previsao'
import { Matricula } from './telas/Matricula'
import { TrocaDeFluxo } from './telas/TrocaDeFluxo'
import { HorariosIndisponiveis } from './telas/HorariosIndisponiveis'
import {
  DESTINOS_COORDENADOR,
  useCaminho,
  useDestino,
  useDestinoAdmin,
  useDestinoCoordenador,
  type DestinoCoordenador,
} from './navegacao'
import { AdminCursos } from './telas/admin/AdminCursos'
import { AdminCoordenadores } from './telas/admin/AdminCoordenadores'
import { AdminPeriodos } from './telas/admin/AdminPeriodos'
import { AdminCoordenacao } from './telas/admin/AdminCoordenacao'
import { PainelCoordenador } from './telas/coordenador/PainelCoordenador'
import { NovoFluxo } from './telas/coordenador/NovoFluxo'
import { ImportarMatriz } from './telas/coordenador/ImportarMatriz'
import { Equivalencias } from './telas/coordenador/Equivalencias'
import { Ofertas } from './telas/coordenador/Ofertas'
import { EditorFluxo } from './telas/coordenador/editor/EditorFluxo'

export function App() {
  const [sessao, setSessao] = useState<Sessao | null>(() => lerSessao())
  const [trocandoFluxo, setTrocandoFluxo] = useState(false)
  const destino = useDestino()
  const destinoAdmin = useDestinoAdmin()
  const destinoCoordenador = useDestinoCoordenador()
  const caminho = useCaminho()

  const atualizarSessao = useCallback((nova: Sessao | null) => {
    salvarSessao(nova)
    setSessao(nova)
    setTrocandoFluxo(false)
  }, [])

  useEffect(() => definirAoExpirar(() => atualizarSessao(null)), [atualizarSessao])

  if (!sessao) return <Acesso aoEntrar={atualizarSessao} />

  const sair = () => atualizarSessao(null)
  const { usuario } = sessao

  // HU22: coordenador e admin institucional vão para o painel de gestão do seu papel.
  if (usuario.papel === 'COORDENADOR') {
    return (
      <>
        <Topo usuario={usuario} aoSair={sair} mostrarNavegacao destino={destinoCoordenador} />
        <TelaCoordenacao usuario={usuario} caminho={caminho} destino={destinoCoordenador} />
      </>
    )
  }
  if (usuario.papel === 'ADMIN_INSTITUCIONAL') {
    // HU01: as telas da coordenação também atendem o admin, em qualquer curso.
    const naCoordenacao = DESTINOS_COORDENADOR.some((d) => d.id === caminho.split('/')[0])
    return (
      <>
        <Topo usuario={usuario} aoSair={sair} mostrarNavegacao destino={naCoordenacao ? 'painel' : destinoAdmin} />
        {naCoordenacao ? (
          <AdminCoordenacao usuario={usuario}>
            {(comoCoordenacao) => (
              <TelaCoordenacao usuario={comoCoordenacao} caminho={caminho} destino={destinoCoordenador} />
            )}
          </AdminCoordenacao>
        ) : (
          <>
            {destinoAdmin === 'cursos' && <AdminCursos />}
            {destinoAdmin === 'coordenadores' && <AdminCoordenadores />}
            {destinoAdmin === 'periodos' && <AdminPeriodos />}
          </>
        )}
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

  // Telas do aluno.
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
    case 'matricula':
      tela = <Matricula usuario={usuario} />
      break
    case 'troca-de-fluxo':
      tela = (
        <TrocaDeFluxo
          usuario={usuario}
          aoTrocar={(fluxoId) => atualizarSessao({ ...sessao, usuario: { ...usuario, fluxoId } })}
        />
      )
      break
    case 'horarios-indisponiveis':
      tela = <HorariosIndisponiveis usuario={usuario} />
      break
  }

  return (
    <>
      <Topo usuario={usuario} aoSair={sair} mostrarNavegacao destino={destino} />
      {tela}
    </>
  )
}

/** Telas da coordenação (HU03 a HU05, HU20), pelo caminho do hash. */
function TelaCoordenacao({
  usuario,
  caminho,
  destino,
}: {
  usuario: Usuario
  caminho: string
  destino: DestinoCoordenador
}) {
  if (caminho === 'fluxos/importar') return <ImportarMatriz usuario={usuario} />
  if (caminho === 'fluxos/editor') return <EditorFluxo usuario={usuario} />
  switch (destino) {
    case 'painel':
      return <PainelCoordenador usuario={usuario} />
    case 'fluxos':
      return <NovoFluxo usuario={usuario} />
    case 'equivalencias':
      return <Equivalencias usuario={usuario} />
    case 'ofertas':
      return <Ofertas usuario={usuario} />
  }
}
