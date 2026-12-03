import { useEffect, useMemo, useRef, useState } from 'react'
import { ErroApi } from '../../../api'
import { Icone } from '../../../componentes/Icone'
import type { DadosDisciplina, Disciplina, FluxoDetalhe, TipoDisciplina } from '../../../tipos'
import { todasDisciplinas } from './useEditorFluxo'

const CODIGO = /^[A-Za-z0-9._-]{1,20}$/
const ESPERA_AUTOSALVAR = 700

interface Formulario {
  codigo: string
  nome: string
  cargaHoraria: string
  creditos: string
  tipo: TipoDisciplina
  semestre: number | null
  preRequisitos: number[]
}

function formularioDe(d: DadosDisciplina): Formulario {
  return {
    codigo: d.codigo,
    nome: d.nome,
    cargaHoraria: String(d.cargaHoraria),
    creditos: String(d.creditos),
    tipo: d.tipo,
    semestre: d.semestre,
    preRequisitos: d.preRequisitos,
  }
}

/** Erros que impedem salvar, conferidos antes de enviar (o servidor confere de novo). */
function errosDe(f: Formulario, outras: Disciplina[]) {
  const erros: Partial<Record<'codigo' | 'nome' | 'cargaHoraria' | 'creditos' | 'semestre', string>> = {}
  if (!CODIGO.test(f.codigo.trim())) erros.codigo = 'Até 20 letras, números, ponto ou hífen'
  else if (outras.some((d) => d.codigo.toLowerCase() === f.codigo.trim().toLowerCase())) erros.codigo = 'Código já usado'
  if (!f.nome.trim()) erros.nome = 'Informe o nome'
  const ch = Number(f.cargaHoraria)
  if (f.cargaHoraria === '' || !Number.isInteger(ch) || ch < 0 || ch > 9999) erros.cargaHoraria = '0 a 9999'
  const cr = Number(f.creditos)
  if (f.creditos === '' || !Number.isInteger(cr) || cr < 0 || cr > 99) erros.creditos = '0 a 99'
  if (f.tipo === 'OBRIGATORIA' && f.semestre == null) erros.semestre = 'Escolha o semestre'
  return erros
}

function dadosDoFormulario(f: Formulario, posicao?: number | null): DadosDisciplina {
  return {
    codigo: f.codigo.trim(),
    nome: f.nome.trim(),
    cargaHoraria: Number(f.cargaHoraria),
    creditos: Number(f.creditos),
    tipo: f.tipo,
    semestre: f.tipo === 'OBRIGATORIA' ? f.semestre : null,
    posicao,
    preRequisitos: f.preRequisitos,
  }
}

/** Disciplinas que dependem (direta ou indiretamente) de {@code id}: não podem virar pré-requisito dela. */
function dependentes(fluxo: FluxoDetalhe, id: number) {
  const porId = new Map(todasDisciplinas(fluxo).map((d) => [d.id, d]))
  const vistas = new Set<number>()
  const pilha = [...(porId.get(id)?.libera ?? [])]
  while (pilha.length) {
    const atual = pilha.pop()!
    if (vistas.has(atual)) continue
    vistas.add(atual)
    pilha.push(...(porId.get(atual)?.libera ?? []))
  }
  return vistas
}

export type ModoPainel =
  | { tipo: 'editar'; disciplina: Disciplina }
  | { tipo: 'nova'; base: DadosDisciplina; titulo: string }

export function PainelEdicao({
  fluxo,
  modo,
  aoSalvar,
  aoCriar,
  aoCriarExterna,
  aoDuplicar,
  aoRemover,
  aoConfirmarExterna,
  aoFechar,
}: {
  fluxo: FluxoDetalhe
  modo: ModoPainel
  aoSalvar: (id: number, dados: DadosDisciplina) => Promise<unknown>
  aoCriar: (dados: DadosDisciplina) => Promise<unknown>
  aoCriarExterna: (codigo: string) => Promise<number>
  aoDuplicar: (d: Disciplina) => void
  aoRemover: (d: Disciplina) => void
  aoConfirmarExterna: (d: Disciplina) => void
  aoFechar: () => void
}) {
  const editando = modo.tipo === 'editar' ? modo.disciplina : null
  const chave = editando ? `e${editando.id}` : `n${modo.tipo === 'nova' ? modo.titulo + modo.base.codigo : ''}`
  const inicial = useMemo(
    () =>
      formularioDe(
        editando
          ? {
              codigo: editando.codigo,
              nome: editando.nome,
              cargaHoraria: editando.cargaHoraria,
              creditos: editando.creditos,
              tipo: editando.tipo,
              semestre: editando.semestre,
              preRequisitos: editando.preRequisitos,
            }
          : (modo as { base: DadosDisciplina }).base,
      ),
    // Só recomeça o formulário ao trocar de disciplina, não a cada salvamento
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [chave],
  )
  const [form, setForm] = useState<Formulario>(inicial)
  const [erroServidor, setErroServidor] = useState<ErroApi | null>(null)
  const [enviando, setEnviando] = useState(false)
  const [buscandoRequisito, setBuscandoRequisito] = useState(false)
  const [busca, setBusca] = useState('')
  const espera = useRef<ReturnType<typeof setTimeout> | null>(null)
  const pendente = useRef<Formulario | null>(null)

  useEffect(() => {
    setForm(inicial)
    setErroServidor(null)
    setBuscandoRequisito(false)
    setBusca('')
  }, [inicial])

  // Ao trocar de disciplina ou fechar, grava o que ainda estava esperando
  useEffect(() => () => salvarAgora(), [chave]) // eslint-disable-line react-hooks/exhaustive-deps

  const todas = todasDisciplinas(fluxo)
  const outras = todas.filter((d) => d.id !== editando?.id)
  const erros = errosDe(form, outras)
  const externa = form.tipo === 'EXTERNA'
  const porId = new Map(todas.map((d) => [d.id, d]))

  function salvarAgora() {
    if (espera.current) clearTimeout(espera.current)
    espera.current = null
    const f = pendente.current
    pendente.current = null
    if (!f || !editando || Object.keys(errosDe(f, outras)).length) return
    // Sem posição: a disciplina fica onde está (ou vai para o fim, se mudou de linha)
    aoSalvar(editando.id, dadosDoFormulario(f))
      .then(() => setErroServidor(null))
      .catch((e) => setErroServidor(e instanceof ErroApi ? e : null))
  }

  /** Texto espera a pessoa parar de digitar; escolhas (semestre, tipo, pré-requisitos) salvam na hora. */
  function alterar(mudanca: Partial<Formulario>, imediato = false) {
    const novo = { ...form, ...mudanca }
    setForm(novo)
    if (!editando) return
    pendente.current = novo
    if (espera.current) clearTimeout(espera.current)
    if (imediato) salvarAgora()
    else espera.current = setTimeout(salvarAgora, ESPERA_AUTOSALVAR)
  }

  async function criar() {
    if (Object.keys(erros).length) return
    setEnviando(true)
    try {
      await aoCriar(dadosDoFormulario(form, (modo as { base: DadosDisciplina }).base.posicao))
      setErroServidor(null)
    } catch (e) {
      setErroServidor(e instanceof ErroApi ? e : null)
    } finally {
      setEnviando(false)
    }
  }

  const bloqueados = editando ? dependentes(fluxo, editando.id) : new Set<number>()
  const termo = busca.trim().toLowerCase()
  const opcoes = todas
    .filter((d) => d.id !== editando?.id && !form.preRequisitos.includes(d.id) && !bloqueados.has(d.id))
    .filter((d) => !termo || d.codigo.toLowerCase().includes(termo) || d.nome.toLowerCase().includes(termo))
    .slice(0, 8)
  const podeCriarExterna =
    CODIGO.test(busca.trim()) && !todas.some((d) => d.codigo.toLowerCase() === busca.trim().toLowerCase())

  async function adicionarRequisito(id: number) {
    alterar({ preRequisitos: [...form.preRequisitos, id] }, true)
    setBusca('')
    setBuscandoRequisito(false)
  }

  const erroDe = (campo: keyof typeof erros) =>
    erroServidor?.doCampo(campo) ?? (form[campo as keyof Formulario] !== inicial[campo as keyof Formulario] || !editando
      ? erros[campo]
      : undefined)

  const liberadas = (editando?.libera ?? []).map((id) => porId.get(id)).filter(Boolean) as Disciplina[]

  return (
    <aside className="ed-painel" aria-label={editando ? `Editar ${editando.codigo}` : 'Nova disciplina'}>
      <div className="ed-painel-topo">
        <div>
          <p className="sobretitulo">{editando ? 'Disciplina selecionada' : 'Nova disciplina'}</p>
          <h2>{editando ? (externa ? 'Pré-requisito externo' : 'Editar disciplina') : modo.tipo === 'nova' ? modo.titulo : ''}</h2>
        </div>
        <button type="button" className="ed-fechar" onClick={aoFechar} aria-label="Fechar">
          ×
        </button>
      </div>

      {editando?.pendente && (
        <div className="ed-pendente">
          <p>
            <strong>{editando.codigo}</strong> veio do CSV e não existe neste fluxo. Confirme que é um pré-requisito de
            fora do fluxo ou corrija o pré-requisito de quem o exige.
          </p>
          <button type="button" className="botao secundario" onClick={() => aoConfirmarExterna(editando)}>
            Confirmar como pré-requisito externo
          </button>
        </div>
      )}

      <div className={externa ? 'ed-campos-linha externa' : 'ed-campos-linha'}>
        <Campo id="ed-codigo" rotulo="Código" erro={erroDe('codigo')}>
          <input
            id="ed-codigo"
            className="coord-mono"
            value={form.codigo}
            maxLength={20}
            onChange={(e) => alterar({ codigo: e.target.value })}
            onBlur={salvarAgora}
          />
        </Campo>
        {!externa && (
          <>
            <Campo id="ed-ch" rotulo="Carga horária" erro={erroDe('cargaHoraria')}>
              <span className="ed-sufixo">
                <input
                  id="ed-ch"
                  inputMode="numeric"
                  value={form.cargaHoraria}
                  onChange={(e) => alterar({ cargaHoraria: e.target.value.replace(/\D/g, '') })}
                  onBlur={salvarAgora}
                />
                <span aria-hidden>h</span>
              </span>
            </Campo>
            <Campo id="ed-cr" rotulo="Créditos" erro={erroDe('creditos')}>
              <input
                id="ed-cr"
                inputMode="numeric"
                value={form.creditos}
                onChange={(e) => alterar({ creditos: e.target.value.replace(/\D/g, '') })}
                onBlur={salvarAgora}
              />
            </Campo>
          </>
        )}
      </div>

      <Campo id="ed-nome" rotulo="Nome da disciplina" erro={erroDe('nome')}>
        <input
          id="ed-nome"
          value={form.nome}
          maxLength={255}
          onChange={(e) => alterar({ nome: e.target.value })}
          onBlur={salvarAgora}
        />
      </Campo>

      {!externa && (
        <>
          {form.tipo === 'OBRIGATORIA' && (
            <Campo id="ed-semestre" rotulo="Semestre" erro={erroDe('semestre')}>
              <select
                id="ed-semestre"
                value={form.semestre ?? ''}
                onChange={(e) => alterar({ semestre: Number(e.target.value) }, true)}
              >
                {form.semestre == null && <option value="">Escolha o semestre</option>}
                {fluxo.semestres.map((s) => (
                  <option key={s.numero} value={s.numero}>
                    {s.numero}º semestre{s.titulo ? ` · ${s.titulo}` : ''}
                  </option>
                ))}
              </select>
              <small>Mover aqui equivale a arrastar o card no fluxograma.</small>
            </Campo>
          )}

          <div className="campo">
            <span id="ed-tipo">Tipo</span>
            <div className="ed-segmentos" role="radiogroup" aria-labelledby="ed-tipo">
              {(['OBRIGATORIA', 'OPTATIVA'] as const).map((tipo) => (
                <button
                  key={tipo}
                  type="button"
                  role="radio"
                  aria-checked={form.tipo === tipo}
                  className={form.tipo === tipo ? 'ativo' : undefined}
                  onClick={() =>
                    form.tipo !== tipo &&
                    alterar(
                      {
                        tipo,
                        semestre:
                          tipo === 'OBRIGATORIA'
                            ? (editando?.semestre ?? (modo.tipo === 'nova' ? modo.base.semestre : null) ?? fluxo.semestres[0]?.numero ?? null)
                            : null,
                      },
                      true,
                    )
                  }
                >
                  {tipo === 'OBRIGATORIA' ? 'Obrigatória' : 'Optativa'}
                </button>
              ))}
            </div>
            {form.tipo === 'OPTATIVA' && <small>Optativas ficam no catálogo, sem semestre (semestre 99).</small>}
          </div>

          <div className="campo">
            <span>Pré-requisitos</span>
            <ul className="ed-requisitos">
              {form.preRequisitos.map((id) => {
                const r = porId.get(id)
                return (
                  <li key={id} className={r?.tipo === 'EXTERNA' ? 'externo' : undefined}>
                    <code>{r?.codigo}</code>
                    <span>{r?.tipo === 'EXTERNA' ? `${r.nome} · externo` : r?.nome}</span>
                    <button
                      type="button"
                      aria-label={`Tirar ${r?.codigo} dos pré-requisitos`}
                      onClick={() => alterar({ preRequisitos: form.preRequisitos.filter((x) => x !== id) }, true)}
                    >
                      ×
                    </button>
                  </li>
                )
              })}
            </ul>
            {buscandoRequisito ? (
              <div className="ed-busca-requisito">
                <input
                  autoFocus
                  value={busca}
                  onChange={(e) => setBusca(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Escape') setBuscandoRequisito(false)
                    if (e.key === 'Enter' && opcoes[0]) {
                      e.preventDefault()
                      void adicionarRequisito(opcoes[0].id)
                    }
                  }}
                  placeholder="Código ou nome da disciplina"
                  aria-label="Buscar pré-requisito"
                />
                <ul role="listbox" aria-label="Pré-requisitos possíveis">
                  {opcoes.map((d) => (
                    <li key={d.id}>
                      <button type="button" role="option" aria-selected={false} onClick={() => void adicionarRequisito(d.id)}>
                        <code>{d.codigo}</code> {d.nome}
                        <small>
                          {d.tipo === 'EXTERNA' ? 'externo' : d.tipo === 'OPTATIVA' ? 'optativa' : `${d.semestre}º semestre`}
                        </small>
                      </button>
                    </li>
                  ))}
                  {podeCriarExterna && (
                    <li>
                      <button
                        type="button"
                        role="option"
                        aria-selected={false}
                        onClick={async () => {
                          const id = await aoCriarExterna(busca.trim())
                          await adicionarRequisito(id)
                        }}
                      >
                        <Icone nome="mais" tamanho={12} /> Criar pré-requisito externo <code>{busca.trim().toUpperCase()}</code>
                      </button>
                    </li>
                  )}
                  {!opcoes.length && !podeCriarExterna && <li className="ed-vazio">Nada encontrado</li>}
                </ul>
              </div>
            ) : (
              <button type="button" className="ed-adicionar-requisito" onClick={() => setBuscandoRequisito(true)}>
                <Icone nome="mais" tamanho={13} /> Adicionar pré-requisito
              </button>
            )}
            {editando && (
              <small className="coord-mono ed-libera">
                {liberadas.length
                  ? `Libera: ${liberadas.map((d) => `${d.codigo} · ${d.nome}`).join(', ')}`
                  : 'Não libera nenhuma disciplina'}
              </small>
            )}
          </div>
        </>
      )}

      {erroServidor && !Object.keys(erros).some((c) => erroServidor.doCampo(c)) && (
        <p className="alerta erro" role="alert">
          {erroServidor.message}
        </p>
      )}

      <div className="ed-painel-acoes">
        {editando ? (
          <>
            {!externa && (
              <button type="button" className="botao secundario" onClick={() => aoDuplicar(editando)}>
                Duplicar
              </button>
            )}
            <button type="button" className="botao perigo-contorno" onClick={() => aoRemover(editando)}>
              <Icone nome="lixeira" tamanho={16} /> Remover
            </button>
          </>
        ) : (
          <>
            <button type="button" className="botao secundario" onClick={aoFechar}>
              Cancelar
            </button>
            <button
              type="button"
              className="botao primario"
              onClick={criar}
              disabled={enviando || Object.keys(erros).length > 0}
            >
              {enviando ? 'Adicionando…' : 'Adicionar disciplina'}
            </button>
          </>
        )}
      </div>
    </aside>
  )
}

function Campo({ id, rotulo, erro, children }: { id: string; rotulo: string; erro?: string; children: React.ReactNode }) {
  return (
    <div className={erro ? 'campo com-erro' : 'campo'}>
      <label htmlFor={id}>{rotulo}</label>
      {children}
      {erro && <small className="erro-campo">{erro}</small>}
    </div>
  )
}
