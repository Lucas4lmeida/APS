import { useEffect, useState, type ReactNode } from 'react'
import { api } from '../../api'
import { Icone } from '../../componentes/Icone'
import type { Curso, FluxoResumo, PeriodoMatricula } from '../../tipos'
import { formatarData, hojeIso, mensagemDe } from '../admin/comum'

/** Curso da coordenação (o coordenador é vinculado a um curso, HU01) e os fluxos dele. */
export function useCursoEFluxos(cursoId: number | undefined) {
  const [curso, setCurso] = useState<Curso | null>(null)
  const [fluxos, setFluxos] = useState<FluxoResumo[] | null>(null)
  const [erro, setErro] = useState<string | null>(null)

  useEffect(() => {
    if (!cursoId) {
      setErro('Seu usuário não está vinculado a um curso. Fale com a administração institucional.')
      return
    }
    Promise.all([api.cursos(), api.fluxos(cursoId)])
      .then(([cursos, lista]) => {
        setCurso(cursos.find((c) => c.id === cursoId) ?? null)
        setFluxos(lista)
      })
      .catch((e) => setErro(mensagemDe(e, 'Erro ao carregar os fluxos do curso')))
  }, [cursoId])

  return { curso, fluxos, erro }
}

/** O período aberto; se não houver, o próximo a abrir; senão, o último encerrado. */
export function periodoEmDestaque(periodos: PeriodoMatricula[]) {
  const hoje = hojeIso()
  const ordenados = [...periodos].sort((a, b) => a.dataInicio.localeCompare(b.dataInicio))
  return (
    ordenados.find((p) => p.aberto) ??
    ordenados.find((p) => p.dataInicio > hoje) ??
    ordenados[ordenados.length - 1] ??
    null
  )
}

/** Instante ISO-8601 → "07 out. 2026", na data local. */
export function formatarInstante(iso: string) {
  const d = new Date(iso)
  return formatarData(`${d.getFullYear()}-${d.getMonth() + 1}-${d.getDate()}`)
}

/** Semestre letivo de hoje (janeiro–junho = .1), como o back-end faz sem período de matrícula. */
export function semestreDeHoje() {
  const hoje = new Date()
  return `${hoje.getFullYear()}.${hoje.getMonth() < 6 ? 1 : 2}`
}

/** "2027.1" → "2027.2"; "2027.2" → "2028.1". */
export function proximoSemestre(semestre: string) {
  const [ano, parte] = semestre.split('.').map(Number)
  return parte === 1 ? `${ano}.2` : `${ano + 1}.1`
}

export const VIGENCIA = /^[0-9]{4}\.[12]$/

export function CabecalhoCoordenacao({
  curso,
  titulo,
  texto,
  voltar,
  extra,
}: {
  curso: Curso | null
  titulo: string
  texto: string
  voltar?: { href: string; rotulo: string }
  extra?: ReactNode
}) {
  return (
    <header className="coord-cabecalho">
      {voltar && (
        <a className="coord-voltar" href={voltar.href}>
          <Icone nome="esquerda" tamanho={14} /> {voltar.rotulo}
        </a>
      )}
      <p className="sobretitulo">{curso?.nome ?? ' '}</p>
      <div className="coord-titulo">
        <h1>{titulo}</h1>
        {extra}
      </div>
      <p className="texto-apoio">{texto}</p>
    </header>
  )
}

export function RodapeCoordenacao() {
  return (
    <footer className="coord-rodape">
      <span>Dados bem cuidados, percursos mais claros. Área de gestão da coordenação.</span>
      <a
        href="https://github.com/Lucas4lmeida/APS/blob/main/docs/historias-de-usuario.md"
        target="_blank"
        rel="noreferrer"
      >
        Guia da coordenação <Icone nome="seta-diagonal" tamanho={12} />
      </a>
    </footer>
  )
}

/** Campo numérico com botões − e + (Figma: "Semestres iniciais", "Créditos optativos exigidos"). */
export function Contador({
  id,
  valor,
  aoMudar,
  minimo,
  maximo,
}: {
  id: string
  valor: number
  aoMudar: (v: number) => void
  minimo: number
  maximo: number
}) {
  const limitar = (v: number) => Math.min(maximo, Math.max(minimo, v))
  return (
    <div className="contador">
      <button type="button" aria-label="Diminuir" onClick={() => aoMudar(limitar(valor - 1))} disabled={valor <= minimo}>
        <Icone nome="menos" tamanho={12} />
      </button>
      <input
        id={id}
        type="number"
        inputMode="numeric"
        min={minimo}
        max={maximo}
        value={Number.isNaN(valor) ? '' : valor}
        onChange={(e) => aoMudar(e.target.value === '' ? Number.NaN : limitar(Number(e.target.value)))}
      />
      <button type="button" aria-label="Aumentar" onClick={() => aoMudar(limitar(valor + 1))} disabled={valor >= maximo}>
        <Icone nome="mais" tamanho={12} />
      </button>
    </div>
  )
}
