import { useEffect, useState } from 'react'
import { api } from '../../api'
import { Icone, type NomeIcone } from '../../componentes/Icone'
import { lerParametro } from '../../navegacao'
import { NOME_ROTULO } from '../../rotulos'
import type { FluxoResumo, PeriodoMatricula, RotuloFluxo, Usuario } from '../../tipos'
import { CabecalhoCoordenacao, formatarInstante, RodapeCoordenacao, useCursoEFluxos } from './comum'

/** Vigente primeiro, depois prévias, em acompanhamento e rascunhos; dentro de cada um, a vigência mais nova. */
const ORDEM: Record<RotuloFluxo, number> = { VIGENTE: 0, PREVIA: 1, EM_ACOMPANHAMENTO: 2, RASCUNHO: 3 }

/** HU03, HU04, HU05: Painel do coordenador (Figma, item D11). */
export function PainelCoordenador({ usuario }: { usuario: Usuario }) {
  const { curso, fluxos, erro } = useCursoEFluxos(usuario.cursoId)
  const [periodo, setPeriodo] = useState<PeriodoMatricula | null | undefined>(undefined)
  const criado = lerParametro('criado')

  useEffect(() => {
    if (!usuario.cursoId) return
    api
      .periodos(usuario.cursoId)
      .then((lista) => setPeriodo(periodoEmDestaque(lista)))
      .catch(() => setPeriodo(null))
  }, [usuario.cursoId])

  const ordenados = [...(fluxos ?? [])].sort(
    (a, b) => ORDEM[a.rotulo] - ORDEM[b.rotulo] || b.vigenciaInicio.localeCompare(a.vigenciaInicio),
  )

  return (
    <main className="pagina coord">
      <CabecalhoCoordenacao
        curso={curso}
        titulo="Painel do coordenador"
        texto="Cuide das matrizes, conecte equivalências e prepare o próximo semestre."
        extra={<span className="selo coord-acesso">Acesso da coordenação</span>}
      />

      {criado && (
        <p className="alerta sucesso" role="status">
          Rascunho {criado} criado. Ele só fica visível para os alunos depois de publicado no editor.
        </p>
      )}

      <div className="coord-atalhos">
        <Atalho
          href="#/fluxos"
          icone="arquivo-envio"
          titulo="Cadastrar Fluxo"
          texto="Monte a matriz no editor visual, semestre a semestre — ou parta de um fluxo existente ou de um CSV."
          rodape="Editor visual · CSV opcional"
        />
        <Atalho
          href="#/equivalencias"
          icone="trocar"
          titulo="Cadastrar Equivalência"
          texto="Conecte disciplinas entre matrizes para reconhecer caminhos já percorridos."
          rodape="Relações entre dois fluxos"
        />
        <Atalho
          href="#/ofertas"
          icone="calendario"
          titulo="Cadastrar Oferta do Período"
          texto="Defina as disciplinas ofertadas, os horários e os docentes de cada período."
          rodape={
            periodo === undefined
              ? 'Período de matrícula'
              : periodo
                ? `Período de matrícula · ${periodo.semestreLetivo}`
                : 'Nenhum período de matrícula cadastrado'
          }
        />
      </div>

      <div className="coord-lista-topo">
        <h2>Fluxos cadastrados</h2>
        {fluxos && (
          <small>
            {fluxos.length} {fluxos.length === 1 ? 'matriz cadastrada' : 'matrizes cadastradas'}
          </small>
        )}
      </div>

      {erro && (
        <p className="alerta erro" role="alert">
          {erro}
        </p>
      )}
      {!fluxos && !erro && <p className="carregando">Carregando fluxos…</p>}
      {fluxos?.length === 0 && (
        <div className="coord-vazio">
          <p>Nenhum fluxo cadastrado ainda.</p>
          <a className="botao primario" href="#/fluxos">
            Cadastrar o primeiro fluxo
          </a>
        </div>
      )}
      <ul className="coord-fluxos">
        {ordenados.map((f) => (
          <CartaoFluxo key={f.id} fluxo={f} curso={curso?.nome} />
        ))}
      </ul>

      <p className="coord-nota">
        <Icone nome="info" />
        Uma base comum para cada percurso. Os cadastros da coordenação alimentam as simulações dos alunos; não
        realizam matrícula oficial.
      </p>

      <RodapeCoordenacao />
    </main>
  )
}

/** O período aberto; se não houver, o próximo a abrir; senão, o último encerrado. */
function periodoEmDestaque(periodos: PeriodoMatricula[]) {
  const hoje = new Date().toISOString().slice(0, 10)
  const ordenados = [...periodos].sort((a, b) => a.dataInicio.localeCompare(b.dataInicio))
  return (
    ordenados.find((p) => p.aberto) ??
    ordenados.find((p) => p.dataInicio > hoje) ??
    ordenados[ordenados.length - 1] ??
    null
  )
}

function Atalho({
  href,
  icone,
  titulo,
  texto,
  rodape,
}: {
  href: string
  icone: NomeIcone
  titulo: string
  texto: string
  rodape: string
}) {
  return (
    <a className="coord-atalho" href={href}>
      <span className="coord-atalho-topo">
        <span className="coord-icone">
          <Icone nome={icone} />
        </span>
        <span className="coord-seta">
          <Icone nome="seta-diagonal" tamanho={16} />
        </span>
      </span>
      <h2>{titulo}</h2>
      <p>{texto}</p>
      <small>{rodape}</small>
    </a>
  )
}

function CartaoFluxo({ fluxo: f, curso }: { fluxo: FluxoResumo; curso?: string }) {
  const rascunho = f.rotulo === 'RASCUNHO'
  const semestres = `${f.quantidadeSemestres} ${f.quantidadeSemestres === 1 ? 'semestre' : 'semestres'}`
  const datas = rascunho
    ? `Rascunho criado em ${formatarInstante(f.criadoEm)}${f.fluxoBaseNome ? ` a partir da Matriz ${f.fluxoBaseNome}` : ''}`
    : `Cadastrado em ${formatarInstante(f.criadoEm)} · atualizado em ${formatarInstante(f.atualizadoEm)}`

  return (
    <li className={f.rotulo === 'VIGENTE' ? 'coord-fluxo atual' : 'coord-fluxo'}>
      <span className={f.rotulo === 'VIGENTE' ? 'coord-icone grande' : 'coord-icone grande neutro'}>
        <Icone nome="caderno" tamanho={22} />
      </span>
      <div className="coord-fluxo-info">
        <h3>
          Matriz {f.nome} <span className={`selo selo-${f.rotulo.toLowerCase()}`}>{NOME_ROTULO[f.rotulo]}</span>
        </h3>
        <p className="coord-mono">
          Fluxo {f.vigenciaInicio} · {semestres}
          {curso ? ` · ${curso}` : ''}
        </p>
        <small>{datas}</small>
      </div>
      <div className="coord-fluxo-totais">
        <strong className="coord-mono">
          {f.quantidadeObrigatorias} {f.quantidadeObrigatorias === 1 ? 'obrigatória' : 'obrigatórias'}
        </strong>
        <small>
          {f.quantidadeOptativas} {f.quantidadeOptativas === 1 ? 'optativa' : 'optativas'} no catálogo · semestre 99
        </small>
      </div>
      {/* O editor visual é a T08 */}
      <a className="botao secundario" href={`#/fluxos/editor?fluxo=${f.id}`}>
        Editar fluxo
      </a>
    </li>
  )
}
