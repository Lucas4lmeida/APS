import { useCallback, useEffect, useRef, useState } from 'react'
import { api, ErroApi } from '../../../api'
import type { AvisoFluxo, DadosDisciplina, Disciplina, FluxoDetalhe } from '../../../tipos'

// Estado do editor de fluxo (HU20). Cada alteração vai na hora para a API (salvamento
// automático), numa fila, para o arrastar e o que se digita no painel não se atropelarem. Para
// "Descartar alterações", cada alteração guarda a operação inversa; descartar aplica as inversas
// da última para a primeira e o fluxo volta a como estava ao abrir o editor.

/** Volta uma alteração. Recebe o fluxo atual, porque algumas inversas dependem dele. */
type Inversa = (atual: FluxoDetalhe) => Promise<FluxoDetalhe>

export type Linha = { tipo: 'semestre'; numero: number } | { tipo: 'optativas' }

/** Todas as disciplinas do fluxo: semestres, catálogo de optativas e pré-requisitos externos. */
export function todasDisciplinas(f: FluxoDetalhe): Disciplina[] {
  return [...f.semestres.flatMap((s) => s.disciplinas), ...f.optativas, ...f.externas]
}

/** Disciplinas da linha, na ordem do editor. */
export function daLinha(f: FluxoDetalhe, linha: Linha): Disciplina[] {
  return linha.tipo === 'optativas' ? f.optativas : (f.semestres.find((s) => s.numero === linha.numero)?.disciplinas ?? [])
}

export function linhaDe(d: Disciplina): Linha | null {
  if (d.tipo === 'OBRIGATORIA' && d.semestre != null) return { tipo: 'semestre', numero: d.semestre }
  if (d.tipo === 'OPTATIVA') return { tipo: 'optativas' }
  return null
}

/** Os dados da disciplina como o editor envia, com a posição atual na linha. */
export function dadosDe(d: Disciplina, f: FluxoDetalhe): DadosDisciplina {
  const linha = linhaDe(d)
  return {
    codigo: d.codigo,
    nome: d.nome,
    creditos: d.creditos,
    cargaHoraria: d.cargaHoraria,
    tipo: d.tipo,
    semestre: d.semestre,
    posicao: linha ? daLinha(f, linha).findIndex((x) => x.id === d.id) : null,
    preRequisitos: d.preRequisitos,
  }
}

export function mensagemDeErro(e: unknown, padrao: string) {
  return e instanceof ErroApi ? e.message : padrao
}

export function useEditorFluxo(fluxoId: number | null) {
  const [fluxo, setFluxo] = useState<FluxoDetalhe | null>(null)
  const [avisos, setAvisos] = useState<AvisoFluxo[]>([])
  const [erroCarga, setErroCarga] = useState<string | null>(null)
  const [salvando, setSalvando] = useState(0)
  const [salvoEm, setSalvoEm] = useState<Date | null>(null)
  const [alteracoes, setAlteracoes] = useState(0)
  const atual = useRef<FluxoDetalhe | null>(null)
  const historico = useRef<Inversa[]>([])
  const fila = useRef<Promise<unknown>>(Promise.resolve())
  // Disciplina removida e recriada ao descartar ganha outro id: inversas antigas usam o novo
  const novosIds = useRef(new Map<number, number>())

  const id = useCallback((original: number) => {
    let resolvido = original
    while (novosIds.current.has(resolvido)) resolvido = novosIds.current.get(resolvido)!
    return resolvido
  }, [])

  const mapear = useCallback(
    (dados: DadosDisciplina): DadosDisciplina => ({ ...dados, preRequisitos: dados.preRequisitos.map(id) }),
    [id],
  )

  const atualizar = useCallback(
    (novo: FluxoDetalhe) => {
      atual.current = novo
      setFluxo(novo)
      if (fluxoId) {
        api
          .avisos(fluxoId)
          .then(setAvisos)
          .catch(() => {})
      }
    },
    [fluxoId],
  )

  useEffect(() => {
    if (!fluxoId) {
      setErroCarga('Escolha um fluxo no Painel do coordenador para abrir o editor.')
      return
    }
    historico.current = []
    setAlteracoes(0)
    api
      .fluxo(fluxoId)
      .then(atualizar)
      .catch((e) => setErroCarga(mensagemDeErro(e, 'Erro ao abrir o fluxo')))
  }, [fluxoId, atualizar])

  /** Põe a operação na fila; erro volta para quem chamou (para mostrar no campo certo). */
  const enfileirar = useCallback(
    <T,>(tarefa: () => Promise<T>): Promise<T> => {
      const execucao = fila.current.then(async () => {
        setSalvando((n) => n + 1)
        try {
          return await tarefa()
        } finally {
          setSalvando((n) => n - 1)
        }
      })
      fila.current = execucao.catch(() => {})
      return execucao
    },
    [],
  )

  const aplicar = useCallback(
    (operacao: (f: FluxoDetalhe) => Promise<{ fluxo: FluxoDetalhe; inversa: Inversa | null }>) =>
      enfileirar(async () => {
        const { fluxo: novo, inversa } = await operacao(atual.current!)
        atualizar(novo)
        setSalvoEm(new Date())
        if (inversa) {
          historico.current.push(inversa)
          setAlteracoes(historico.current.length)
        }
        return novo
      }),
    [enfileirar, atualizar],
  )

  const porCodigo = (f: FluxoDetalhe, codigo: string) =>
    todasDisciplinas(f).find((d) => d.codigo.toLowerCase() === codigo.toLowerCase())

  return {
    fluxo,
    avisos,
    erroCarga,
    salvando: salvando > 0,
    salvoEm,
    alteracoes,

    /** Espera o que está na fila ser gravado. */
    aguardar: () => fila.current,

    /** Devolve o id da disciplina criada. */
    adicionarDisciplina: (dados: DadosDisciplina) =>
      aplicar(async () => {
        const novo = await api.adicionarDisciplina(fluxoId!, dados)
        const criada = porCodigo(novo, dados.codigo)!
        return { fluxo: novo, inversa: async () => api.removerDisciplina(id(criada.id)) }
      }).then((f) => porCodigo(f, dados.codigo)!.id),

    editarDisciplina: (disciplinaId: number, dados: DadosDisciplina) =>
      aplicar(async (f) => {
        const antes = todasDisciplinas(f).find((d) => d.id === disciplinaId)!
        const antigos = dadosDe(antes, f)
        const novo = await api.editarDisciplina(disciplinaId, dados)
        // Confirmar externa não tem volta pela API: essa parte fica, o resto é desfeito
        return { fluxo: novo, inversa: async () => api.editarDisciplina(id(disciplinaId), mapear(antigos)) }
      }),

    removerDisciplina: (disciplinaId: number) =>
      aplicar(async (f) => {
        const todas = todasDisciplinas(f)
        const removida = todas.find((d) => d.id === disciplinaId)!
        const antigos = dadosDe(removida, f)
        const dependentes = todas
          .filter((d) => d.preRequisitos.includes(disciplinaId))
          .map((d) => ({ id: d.id, dados: dadosDe(d, f) }))
        const novo = await api.removerDisciplina(disciplinaId)
        return {
          fluxo: novo,
          inversa: async () => {
            let resultado = await api.adicionarDisciplina(fluxoId!, mapear(antigos))
            novosIds.current.set(disciplinaId, porCodigo(resultado, antigos.codigo)!.id)
            for (const dep of dependentes) resultado = await api.editarDisciplina(id(dep.id), mapear(dep.dados))
            return resultado
          },
        }
      }),

    adicionarSemestre: (titulo?: string | null) =>
      aplicar(async () => {
        const novo = await api.adicionarSemestre(fluxoId!, titulo)
        const numero = Math.max(...novo.semestres.map((s) => s.numero))
        return { fluxo: novo, inversa: async () => api.removerSemestre(fluxoId!, numero) }
      }),

    renomearSemestre: (numero: number, titulo: string | null) =>
      aplicar(async (f) => {
        const antigo = f.semestres.find((s) => s.numero === numero)?.titulo ?? null
        const novo = await api.renomearSemestre(fluxoId!, numero, titulo)
        return { fluxo: novo, inversa: async () => api.renomearSemestre(fluxoId!, numero, antigo) }
      }),

    /** A volta recoloca o semestre no meio: acrescenta um no fim e desce as disciplinas e títulos. */
    removerSemestre: (numero: number) =>
      aplicar(async (f) => {
        const titulo = f.semestres.find((s) => s.numero === numero)?.titulo ?? null
        const novo = await api.removerSemestre(fluxoId!, numero)
        return {
          fluxo: novo,
          inversa: async () => {
            let r = await api.adicionarSemestre(fluxoId!, null)
            const ultimo = Math.max(...r.semestres.map((s) => s.numero))
            for (let k = ultimo; k > numero; k--) {
              const anterior = r.semestres.find((s) => s.numero === k - 1)!
              for (const [posicao, d] of [...anterior.disciplinas].entries()) {
                r = await api.editarDisciplina(d.id, { ...dadosDe(d, r), semestre: k, posicao })
              }
              r = await api.renomearSemestre(fluxoId!, k, anterior.titulo)
            }
            return api.renomearSemestre(fluxoId!, numero, titulo)
          },
        }
      }),

    /** Publicar não tem volta: as alterações anteriores deixam de poder ser descartadas. */
    publicar: () =>
      enfileirar(async () => {
        const novo = await api.publicarFluxo(fluxoId!)
        atualizar(novo)
        historico.current = []
        setAlteracoes(0)
        setSalvoEm(new Date())
        return novo
      }),

    /** Desfaz as alterações desta sessão, da última para a primeira. */
    descartar: () =>
      enfileirar(async () => {
        while (historico.current.length > 0) {
          const inversa = historico.current[historico.current.length - 1]
          atualizar(await inversa(atual.current!))
          historico.current.pop()
          setAlteracoes(historico.current.length)
        }
        setSalvoEm(new Date())
      }),
  }
}
