import { useCallback, useEffect, useState } from 'react'
import { api, ErroApi } from '../../api'
import { lerParametro } from '../../navegacao'
import type { Curso } from '../../tipos'

const MESES = ['jan.', 'fev.', 'mar.', 'abr.', 'maio', 'jun.', 'jul.', 'ago.', 'set.', 'out.', 'nov.', 'dez.']

function partes(iso: string) {
  const [ano, mes, dia] = iso.split('-').map(Number)
  return { ano, mes, dia }
}

/** "2026-09-28" → "28 set. 2026". */
export function formatarData(iso: string) {
  const { ano, mes, dia } = partes(iso)
  return `${String(dia).padStart(2, '0')} ${MESES[mes - 1]} ${ano}`
}

/** "28 set. – 16 out. 2026", repetindo o ano só quando muda. */
export function formatarIntervalo(inicio: string, fim: string) {
  const a = partes(inicio)
  const b = partes(fim)
  const primeiro = `${String(a.dia).padStart(2, '0')} ${MESES[a.mes - 1]}${a.ano !== b.ano ? ` ${a.ano}` : ''}`
  return `${primeiro} – ${formatarData(fim)}`
}

/** Data local de hoje no formato AAAA-MM-DD. */
export function hojeIso() {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/** "Ana e Bruno", "Ana, Bruno e Carla". */
export function juntarNomes(nomes: string[]) {
  if (nomes.length <= 1) return nomes.join('')
  return `${nomes.slice(0, -1).join(', ')} e ${nomes[nomes.length - 1]}`
}

export function mensagemDe(e: unknown, padrao: string) {
  return e instanceof ErroApi ? e.message : padrao
}

/** Lista de cursos, recarregável depois de cadastrar, editar ou remover. */
export function useCursos() {
  const [cursos, setCursos] = useState<Curso[] | null>(null)
  const [erro, setErro] = useState<string | null>(null)
  const recarregar = useCallback(
    () =>
      api
        .cursos()
        .then((lista) => {
          setCursos(lista)
          return lista
        })
        .catch((e) => {
          setErro(mensagemDe(e, 'Erro ao carregar os cursos'))
          return [] as Curso[]
        }),
    [],
  )
  useEffect(() => {
    recarregar()
  }, [recarregar])
  return { cursos, erro, recarregar }
}

/**
 * Curso escolhido nas telas de Coordenadores e Períodos: o de ?curso= na URL ou o primeiro da
 * lista. Trocar o curso atualiza a URL, então recarregar a página mantém a escolha.
 */
export function useCursoEscolhido(cursos: Curso[] | null, destino: 'coordenadores' | 'periodos') {
  const [id, setId] = useState<number | null>(() => Number(lerParametro('curso')) || null)
  useEffect(() => {
    const aoMudar = () => setId(Number(lerParametro('curso')) || null)
    window.addEventListener('hashchange', aoMudar)
    return () => window.removeEventListener('hashchange', aoMudar)
  }, [])
  const curso = cursos?.find((c) => c.id === id) ?? cursos?.[0] ?? null
  const escolher = (novo: number) => {
    window.location.hash = `#/${destino}?curso=${novo}`
  }
  return { curso, escolher }
}

export function Dica({ ok, children }: { ok: boolean; children: React.ReactNode }) {
  return (
    <p className={ok ? 'admin-dica ok' : 'admin-dica aviso'}>
      <span className="admin-icone" aria-hidden>
        {ok ? '✓' : '!'}
      </span>
      <span>{children}</span>
    </p>
  )
}

export function Nota({ children }: { children: React.ReactNode }) {
  return (
    <p className="admin-nota">
      <span className="admin-icone" aria-hidden>
        i
      </span>
      <span>{children}</span>
    </p>
  )
}

export function Busca({ valor, aoMudar, rotulo }: { valor: string; aoMudar: (v: string) => void; rotulo: string }) {
  return (
    <input
      className="busca admin-busca"
      type="search"
      value={valor}
      onChange={(e) => aoMudar(e.target.value)}
      placeholder={rotulo}
      aria-label={rotulo}
    />
  )
}

export const RODAPE = 'Dados bem cuidados, percursos mais claros. Área da administração institucional.'
