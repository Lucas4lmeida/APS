import { useEffect, useMemo, useState } from 'react'
import { ErroApi } from '../../../api'
import { CartaoDisciplina } from '../../../componentes/CartaoDisciplina'
import { Dialogo } from '../../../componentes/Dialogo'
import { Icone } from '../../../componentes/Icone'
import { lerParametro } from '../../../navegacao'
import { NOME_ROTULO } from '../../../rotulos'
import type { AvisoFluxo, DadosDisciplina, Disciplina, FluxoDetalhe, Usuario } from '../../../tipos'
import { RodapeCoordenacao, useCursoEFluxos } from '../comum'
import { LinhaEditor, type Destino } from './LinhaEditor'
import { PainelEdicao, type ModoPainel } from './PainelEdicao'
import { dadosDe, daLinha, linhaDe, mensagemDeErro, todasDisciplinas, useEditorFluxo, type Linha } from './useEditorFluxo'

/** Semestres sempre abertos; os demais podem ficar recolhidos para focar na edição (Figma). */
const ABERTOS = 4

function doisDigitos(n: number) {
  return String(n).padStart(2, '0')
}

function hora(data: Date) {
  return data.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' })
}

/** Texto curto do aviso para o rodapé do card (Figma: "Pré CC120 · mesmo semestre"). */
function avisosPorCard(avisos: AvisoFluxo[], porId: Map<number, Disciplina>) {
  const porCard = new Map<number, string>()
  for (const a of avisos) {
    if (a.tipo === 'PRE_REQUISITO_FORA_DE_ORDEM' && a.disciplinaId && a.preRequisitoId) {
      const d = porId.get(a.disciplinaId)
      const r = porId.get(a.preRequisitoId)
      if (d && r) porCard.set(d.id, `Pré ${r.codigo} · ${r.semestre === d.semestre ? 'mesmo semestre' : `${r.semestre}º semestre`}`)
    }
    if (a.tipo === 'EXTERNA_PENDENTE' && a.disciplinaId) {
      for (const d of porId.values()) {
        if (d.preRequisitos.includes(a.disciplinaId)) porCard.set(d.id, `Pré ${a.codigo} · não encontrado`)
      }
    }
  }
  return porCard
}

/** HU20: Editor de fluxo (Figma "Editor de fluxo"). */
export function EditorFluxo({ usuario }: { usuario: Usuario }) {
  const fluxoId = Number(lerParametro('fluxo')) || null
  const { curso, fluxos } = useCursoEFluxos(usuario.cursoId)
  const ed = useEditorFluxo(fluxoId)
  const [selecionada, setSelecionada] = useState<number | null>(null)
  const [nova, setNova] = useState<Extract<ModoPainel, { tipo: 'nova' }> | null>(null)
  const [busca, setBusca] = useState('')
  const [expandido, setExpandido] = useState(false)
  const [arrastando, setArrastando] = useState<number | null>(null)
  const [destino, setDestino] = useState<Destino | null>(null)
  const [verComoAluno, setVerComoAluno] = useState(false)
  const [removendo, setRemovendo] = useState<Disciplina | null>(null)
  const [descartando, setDescartando] = useState(false)
  const [mensagem, setMensagem] = useState<{ tipo: 'erro' | 'sucesso'; texto: string } | null>(null)
  const [anuncio, setAnuncio] = useState('')
  const [focar, setFocar] = useState<number | null>(null)

  const fluxo = ed.fluxo
  const todas = useMemo(() => (fluxo ? todasDisciplinas(fluxo) : []), [fluxo])
  const porId = useMemo(() => new Map(todas.map((d) => [d.id, d])), [todas])
  const avisoNoCard = useMemo(() => avisosPorCard(ed.avisos, porId), [ed.avisos, porId])
  const resumo = fluxos?.find((f) => f.id === fluxoId)

  // Depois de mover pelo teclado, o foco volta ao card na nova posição
  useEffect(() => {
    if (focar == null) return
    document.querySelector<HTMLElement>(`[data-disciplina="${focar}"]`)?.focus()
    setFocar(null)
  }, [fluxo, focar])

  // A disciplina selecionada pode ter sido removida
  useEffect(() => {
    if (selecionada != null && !porId.has(selecionada)) setSelecionada(null)
  }, [porId, selecionada])

  const termo = busca.trim().toLowerCase()
  const encontradas = useMemo(
    () =>
      termo
        ? new Set(todas.filter((d) => d.codigo.toLowerCase().includes(termo) || d.nome.toLowerCase().includes(termo)).map((d) => d.id))
        : null,
    [todas, termo],
  )
  const esmaecidas = encontradas ? new Set(todas.filter((d) => !encontradas.has(d.id)).map((d) => d.id)) : null

  if (ed.erroCarga) {
    return (
      <main className="pagina coord">
        <p className="alerta erro" role="alert">
          {ed.erroCarga}
        </p>
        <a className="botao secundario" href="#/painel">
          Voltar ao painel
        </a>
      </main>
    )
  }
  if (!fluxo) {
    return (
      <main className="pagina coord">
        <p className="carregando">Abrindo o editor…</p>
      </main>
    )
  }

  const publicado = fluxo.status === 'PUBLICADO'
  const obrigatorias = fluxo.semestres.flatMap((s) => s.disciplinas)
  const horasObrigatorias = obrigatorias.reduce((t, d) => t + d.cargaHoraria, 0)
  const ultimoSemestre = fluxo.semestres.length ? Math.max(...fluxo.semestres.map((s) => s.numero)) : 0

  // ---------- Ações ----------

  function erro(e: unknown, padrao: string) {
    setMensagem({ tipo: 'erro', texto: mensagemDeErro(e, padrao) })
  }

  function anunciar(texto: string) {
    setAnuncio(texto)
    setMensagem(null)
  }

  function mover(d: Disciplina, linha: Linha, posicao: number, comTeclado = false) {
    const dados: DadosDisciplina = {
      ...dadosDe(d, fluxo!),
      tipo: linha.tipo === 'semestre' ? 'OBRIGATORIA' : 'OPTATIVA',
      semestre: linha.tipo === 'semestre' ? linha.numero : null,
      posicao,
    }
    ed.editarDisciplina(d.id, dados)
      .then(() => {
        anunciar(
          `${d.codigo} movida para ${linha.tipo === 'semestre' ? `o ${linha.numero}º semestre` : 'o catálogo de optativas'}, posição ${posicao + 1}`,
        )
        if (comTeclado) setFocar(d.id)
      })
      .catch((e) => erro(e, 'Não foi possível mover a disciplina'))
  }

  function soltar() {
    const id = arrastando
    const alvo = destino
    setArrastando(null)
    setDestino(null)
    if (id == null || !alvo) return
    const d = porId.get(id)
    if (d) mover(d, alvo.linha, alvo.posicao)
  }

  function moverTeclado(d: Disciplina, direcao: 'esquerda' | 'direita' | 'cima' | 'baixo') {
    const linha = linhaDe(d)
    if (!linha) return
    const atual = daLinha(fluxo!, linha).findIndex((x) => x.id === d.id)
    if (direcao === 'esquerda' || direcao === 'direita') {
      const tamanho = daLinha(fluxo!, linha).length
      const posicao = atual + (direcao === 'esquerda' ? -1 : 1)
      if (posicao >= 0 && posicao < tamanho) mover(d, linha, posicao, true)
      return
    }
    if (linha.tipo !== 'semestre') return
    const numero = linha.numero + (direcao === 'cima' ? -1 : 1)
    if (fluxo!.semestres.some((s) => s.numero === numero)) {
      mover(d, { tipo: 'semestre', numero }, Math.min(atual, daLinha(fluxo!, { tipo: 'semestre', numero }).length), true)
    }
  }

  function selecionar(id: number) {
    setNova(null)
    setSelecionada(id)
  }

  function novaNaLinha(linha: Linha) {
    setSelecionada(null)
    setNova({
      tipo: 'nova',
      titulo: linha.tipo === 'semestre' ? `No ${linha.numero}º semestre` : 'No catálogo de optativas',
      base: {
        codigo: '',
        nome: '',
        creditos: 4,
        cargaHoraria: 68,
        tipo: linha.tipo === 'semestre' ? 'OBRIGATORIA' : 'OPTATIVA',
        semestre: linha.tipo === 'semestre' ? linha.numero : null,
        posicao: null,
        preRequisitos: [],
      },
    })
  }

  function duplicar(d: Disciplina) {
    const dados = dadosDe(d, fluxo!)
    setSelecionada(null)
    setNova({
      tipo: 'nova',
      titulo: `Duplicar ${d.codigo}`,
      base: { ...dados, codigo: '', posicao: dados.posicao == null ? null : dados.posicao + 1 },
    })
  }

  async function criar(dados: DadosDisciplina) {
    const id = await ed.adicionarDisciplina(dados)
    setNova(null)
    setSelecionada(id)
    anunciar(`${dados.codigo} adicionada`)
  }

  async function criarExterna(codigo: string) {
    return ed.adicionarDisciplina({
      codigo: codigo.toUpperCase(),
      nome: `Pré-requisito externo ${codigo.toUpperCase()}`,
      creditos: 0,
      cargaHoraria: 0,
      tipo: 'EXTERNA',
      semestre: null,
      preRequisitos: [],
    })
  }

  function confirmarExterna(d: Disciplina) {
    ed.editarDisciplina(d.id, { ...dadosDe(d, fluxo!), pendente: false })
      .then(() => anunciar(`${d.codigo} confirmado como pré-requisito externo`))
      .catch((e) => erro(e, 'Não foi possível confirmar o pré-requisito'))
  }

  async function remover() {
    const d = removendo
    setRemovendo(null)
    if (!d) return
    try {
      await ed.removerDisciplina(d.id)
      setSelecionada(null)
      anunciar(`${d.codigo} removida`)
    } catch (e) {
      erro(e, 'Não foi possível remover a disciplina')
    }
  }

  async function publicar() {
    try {
      await ed.publicar()
      setMensagem({ tipo: 'sucesso', texto: `Fluxo ${fluxo!.nome} publicado: os alunos já podem vê-lo.` })
    } catch (e) {
      setMensagem({
        tipo: 'erro',
        texto: e instanceof ErroApi && e.status === 409 ? 'Resolva os avisos antes de publicar o fluxo.' : mensagemDeErro(e, 'Não foi possível publicar'),
      })
    }
  }

  async function descartar() {
    setDescartando(false)
    setSelecionada(null)
    setNova(null)
    try {
      await ed.descartar()
      setMensagem({ tipo: 'sucesso', texto: 'Alterações descartadas: o fluxo voltou a como estava ao abrir o editor.' })
    } catch (e) {
      erro(e, 'Não foi possível descartar todas as alterações')
    }
  }

  async function salvar() {
    // Tirar o foco do campo grava o que ainda estava esperando o fim da digitação
    ;(document.activeElement as HTMLElement | null)?.blur()
    await new Promise((r) => setTimeout(r, 0))
    await ed.aguardar()
    setMensagem({ tipo: 'sucesso', texto: `${publicado ? 'Alterações salvas' : 'Rascunho salvo'} às ${hora(new Date())}.` })
  }

  // ---------- Linhas ----------

  const comDestaque = (numero: number) =>
    fluxo!.semestres
      .find((s) => s.numero === numero)!
      .disciplinas.some((d) => d.id === selecionada || avisoNoCard.has(d.id) || encontradas?.has(d.id))
  const recolhidos = new Set(
    !expandido && arrastando == null && fluxo.semestres.length > ABERTOS + 1
      ? fluxo.semestres.filter((s, i) => i >= ABERTOS && !comDestaque(s.numero)).map((s) => s.numero)
      : [],
  )

  const blocos: ({ tipo: 'linha'; numero: number } | { tipo: 'recolhido'; numeros: number[] })[] = []
  for (const s of fluxo.semestres) {
    const anterior = blocos[blocos.length - 1]
    if (!recolhidos.has(s.numero)) blocos.push({ tipo: 'linha', numero: s.numero })
    else if (anterior?.tipo === 'recolhido') anterior.numeros.push(s.numero)
    else blocos.push({ tipo: 'recolhido', numeros: [s.numero] })
  }

  const propsLinha = {
    porId,
    avisos: avisoNoCard,
    selecionada,
    esmaecidas,
    arrastando,
    destino,
    aoSelecionar: selecionar,
    aoArrastar: setArrastando,
    aoMarcarDestino: setDestino,
    aoSoltar: soltar,
    aoMoverTeclado: moverTeclado,
  }

  const modoPainel: ModoPainel | null = nova
    ? nova
    : selecionada != null && porId.has(selecionada)
      ? { tipo: 'editar', disciplina: porId.get(selecionada)! }
      : null

  const origem = resumo?.fluxoBaseNome ? `a partir da Matriz ${resumo.fluxoBaseNome}` : 'do zero'

  return (
    <main className="pagina coord editor">
      <header className="coord-cabecalho">
        <a className="coord-voltar" href="#/painel">
          <Icone nome="esquerda" tamanho={14} /> Fluxos cadastrados
        </a>
        <p className="sobretitulo">{curso?.nome ?? fluxo.curso.nome}</p>
        <div className="ed-cabecalho">
          <div>
            <h1>
              Fluxo {fluxo.nome}{' '}
              <span className={`selo selo-${fluxo.rotulo.toLowerCase()} ed-selo`}>{NOME_ROTULO[fluxo.rotulo]}</span>
            </h1>
            <p className="texto-apoio">
              {publicado
                ? 'Fluxo publicado e visível para os alunos. As alterações valem na hora; disciplinas já marcadas por alunos não podem ser removidas.'
                : `Rascunho criado ${origem}. Adicione, mova e ajuste disciplinas direto no fluxograma.`}
            </p>
          </div>
          <div className="ed-botoes">
            <a className="botao secundario" href="#/fluxos/importar">
              <Icone nome="arquivo-envio" tamanho={16} /> Importar CSV
            </a>
            <button type="button" className="botao secundario" onClick={() => setVerComoAluno(true)}>
              <Icone nome="olho" tamanho={16} /> Ver como aluno
            </button>
            {!publicado && (
              <button type="button" className="botao primario" onClick={publicar} disabled={ed.salvando}>
                <Icone nome="nuvem" tamanho={16} /> Publicar fluxo
              </button>
            )}
          </div>
        </div>
      </header>

      <section className="coord-cartao ed-resumo" aria-label="Resumo do fluxo">
        <Numero valor={fluxo.semestres.length} rotulo={fluxo.semestres.length === 1 ? 'semestre' : 'semestres'} apoio="qualquer quantidade" />
        <Numero
          valor={obrigatorias.length}
          rotulo={obrigatorias.length === 1 ? 'obrigatória' : 'obrigatórias'}
          apoio={`${horasObrigatorias.toLocaleString('pt-BR')} h no total`}
        />
        <Numero
          valor={fluxo.optativas.length}
          rotulo={fluxo.optativas.length === 1 ? 'optativa' : 'optativas'}
          apoio={`catálogo · ${fluxo.creditosOptativosExigidos} cr exigidos`}
          classe="optativas"
        />
        <Numero
          valor={ed.avisos.length}
          rotulo={ed.avisos.length === 1 ? 'aviso' : 'avisos'}
          apoio={ed.avisos.length ? 'revisar antes de publicar' : 'pronto para publicar'}
          classe={ed.avisos.length ? 'avisos' : 'sem-avisos'}
        />
        <p className="ed-salvo" role="status">
          <Icone nome="nuvem" tamanho={16} />
          {ed.salvando
            ? 'Salvando…'
            : ed.salvoEm
              ? `${publicado ? 'Alterações salvas' : 'Rascunho salvo automaticamente'} às ${hora(ed.salvoEm)}`
              : 'As alterações são salvas automaticamente'}
        </p>
      </section>

      {mensagem && (
        <p className={`alerta ${mensagem.tipo}`} role={mensagem.tipo === 'erro' ? 'alert' : 'status'}>
          {mensagem.texto}
        </p>
      )}
      <p className="visualmente-oculto" aria-live="polite">
        {anuncio}
      </p>

      <div className="ed-corpo">
        <section className="coord-cartao ed-fluxograma">
          <div className="ed-fluxograma-topo">
            <div>
              <h2>Fluxograma por semestre</h2>
              <p className="texto-apoio">Arraste cards entre semestres — cada um aceita qualquer quantidade.</p>
            </div>
            <label className="coord-busca ed-busca">
              <Icone nome="busca" />
              <input
                type="search"
                value={busca}
                onChange={(e) => setBusca(e.target.value)}
                placeholder="Buscar disciplina"
                aria-label="Buscar disciplina"
              />
            </label>
            <button
              type="button"
              className="botao secundario"
              onClick={() => ed.adicionarSemestre().catch((e) => erro(e, 'Não foi possível adicionar o semestre'))}
            >
              <Icone nome="mais" tamanho={14} /> Adicionar semestre
            </button>
          </div>

          <div className="ed-legenda">
            <span className="sobretitulo">Legenda</span>
            <span>
              <i className="ed-chave" /> Obrigatória
            </span>
            <span>
              <i className="ed-chave optativa" /> Optativa
            </span>
            <span>
              <i className="ed-chave aviso" /> Com aviso
            </span>
            <span>
              <i className="ed-chave selecionada" /> Selecionada
            </span>
            <span className="ed-legenda-dica">
              <span className="ed-alca" aria-hidden /> arraste para mover · Alt + setas no teclado · role a linha para ver todas
            </span>
          </div>

          {fluxo.semestres.length === 0 && (
            <p className="carregando">O fluxo ainda não tem semestres. Adicione o primeiro para começar.</p>
          )}

          {blocos.map((b) => {
            if (b.tipo === 'recolhido') {
              const semestres = fluxo.semestres.filter((s) => b.numeros.includes(s.numero))
              const total = semestres.reduce((t, s) => t + s.disciplinas.length, 0)
              const primeiro = b.numeros[0]
              const ultimo = b.numeros[b.numeros.length - 1]
              return (
                <div className="ed-recolhido" key={`r${primeiro}`}>
                  <Icone nome="baixo" tamanho={14} />
                  <h3>{primeiro === ultimo ? `${primeiro}º semestre` : `${primeiro}º a ${ultimo}º semestre`}</h3>
                  <span>
                    {total} {total === 1 ? 'disciplina' : 'disciplinas'} · sem avisos · recolhidos para focar na edição
                  </span>
                  <button type="button" className="botao-link" onClick={() => setExpandido(true)}>
                    Expandir
                  </button>
                </div>
              )
            }
            const s = fluxo.semestres.find((x) => x.numero === b.numero)!
            const horas = s.disciplinas.reduce((t, d) => t + d.cargaHoraria, 0)
            return (
              <LinhaEditor
                key={s.numero}
                linha={{ tipo: 'semestre', numero: s.numero }}
                titulo={`${s.numero}º semestre`}
                subtitulo={s.titulo}
                resumo={`${s.disciplinas.length} ${s.disciplinas.length === 1 ? 'disciplina' : 'disciplinas'} · ${horas} h`}
                disciplinas={s.disciplinas}
                aoAdicionar={() => novaNaLinha({ tipo: 'semestre', numero: s.numero })}
                aoRenomear={(titulo) =>
                  ed.renomearSemestre(s.numero, titulo).catch((e) => erro(e, 'Não foi possível renomear o semestre'))
                }
                aoRemover={() =>
                  ed.removerSemestre(s.numero)
                    .then(() => anunciar(`${s.numero}º semestre removido`))
                    .catch((e) => erro(e, 'Não foi possível remover o semestre'))
                }
                {...propsLinha}
              />
            )
          })}

          {expandido && fluxo.semestres.length > ABERTOS + 1 && (
            <button type="button" className="botao-link ed-recolher" onClick={() => setExpandido(false)}>
              Recolher semestres sem avisos
            </button>
          )}

          <button
            type="button"
            className="ed-novo-semestre"
            onClick={() => ed.adicionarSemestre().catch((e) => erro(e, 'Não foi possível adicionar o semestre'))}
            disabled={ultimoSemestre >= 98}
          >
            <Icone nome="mais" tamanho={16} /> Adicionar {ultimoSemestre + 1}º semestre
          </button>

          <div className="ed-catalogo">
            <h2>
              Catálogo de optativas <span className="selo ed-selo-optativas">semestre 99 · sem ordem fixa</span>
            </h2>
            <LinhaEditor
              linha={{ tipo: 'optativas' }}
              titulo="Optativas"
              subtitulo="Semestre 99"
              resumo={`${fluxo.optativas.length} ${fluxo.optativas.length === 1 ? 'disciplina' : 'disciplinas'}`}
              disciplinas={fluxo.optativas}
              aoAdicionar={() => novaNaLinha({ tipo: 'optativas' })}
              {...propsLinha}
            />
          </div>

          {fluxo.externas.length > 0 && (
            <div className="ed-externas">
              <h3>Pré-requisitos externos</h3>
              <p className="texto-apoio">De fora do fluxo: não aparecem nas linhas nem contam no progresso.</p>
              <ul>
                {fluxo.externas.map((e) => (
                  <li key={e.id}>
                    <button
                      type="button"
                      className={[e.pendente ? 'pendente' : '', selecionada === e.id ? 'selecionada' : ''].join(' ')}
                      onClick={() => selecionar(e.id)}
                    >
                      <code>{e.codigo}</code> {e.pendente ? 'não encontrado no CSV' : e.nome}
                    </button>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </section>

        <div className="ed-lateral">
          {modoPainel ? (
            <PainelEdicao
              fluxo={fluxo}
              modo={modoPainel}
              aoSalvar={(id, dados) => ed.editarDisciplina(id, dados)}
              aoCriar={criar}
              aoCriarExterna={criarExterna}
              aoDuplicar={duplicar}
              aoRemover={setRemovendo}
              aoConfirmarExterna={confirmarExterna}
              aoFechar={() => {
                setSelecionada(null)
                setNova(null)
              }}
            />
          ) : (
            <aside className="ed-painel vazio">
              <p className="sobretitulo">Disciplina selecionada</p>
              <h2>Nenhuma</h2>
              <p className="texto-apoio">
                Clique num card para editar código, nome, créditos, semestre, tipo e pré-requisitos, ou use o “+” no fim
                de uma linha para adicionar uma disciplina.
              </p>
            </aside>
          )}

          {ed.avisos.length > 0 && (
            <PainelAvisos
              avisos={ed.avisos}
              fluxo={fluxo}
              porId={porId}
              aoSelecionar={selecionar}
              aoMover={(d, numero) => mover(d, { tipo: 'semestre', numero }, daLinha(fluxo, { tipo: 'semestre', numero }).length)}
              aoAdicionarSemestreEMover={async (d, numero) => {
                // O destino é sempre o semestre logo depois do último
                try {
                  await ed.adicionarSemestre()
                  mover(d, { tipo: 'semestre', numero }, 0)
                } catch (e) {
                  erro(e, 'Não foi possível adicionar o semestre')
                }
              }}
              aoConfirmarExterna={confirmarExterna}
            />
          )}

          <p className="coord-nota ed-nota">
            <Icone nome="info" />
            Tem a matriz em planilha? Use Importar CSV para preencher o fluxograma de uma vez — depois ajuste tudo aqui, sem
            editar o arquivo.
          </p>
        </div>
      </div>

      <div className="coord-acoes ed-acoes">
        <p>Publicar disponibiliza o fluxo para as simulações dos alunos. Rascunhos ficam visíveis só para a coordenação.</p>
        <button
          type="button"
          className="botao secundario"
          onClick={() => setDescartando(true)}
          disabled={ed.alteracoes === 0 || ed.salvando}
          title={ed.alteracoes === 0 ? 'Nenhuma alteração desde que o editor foi aberto' : undefined}
        >
          Descartar alterações
        </button>
        <button type="button" className="botao primario" onClick={salvar}>
          {publicado ? 'Salvar alterações' : 'Salvar rascunho'}
        </button>
      </div>

      <RodapeCoordenacao />

      <Dialogo
        titulo={`Remover ${removendo?.codigo ?? ''}?`}
        aberto={!!removendo}
        aoFechar={() => setRemovendo(null)}
        acoes={
          <>
            <button type="button" className="botao secundario" onClick={() => setRemovendo(null)}>
              Cancelar
            </button>
            <button type="button" className="botao perigo" onClick={remover}>
              Remover
            </button>
          </>
        }
      >
        <p className="texto-apoio">
          {removendo?.nome} sai do fluxo e da lista de pré-requisitos das outras disciplinas, e também das ofertas,
          equivalências e planejamentos dos alunos em que estiver. “Descartar alterações” traz tudo de volta.
        </p>
      </Dialogo>

      <Dialogo
        titulo="Descartar as alterações?"
        aberto={descartando}
        aoFechar={() => setDescartando(false)}
        acoes={
          <>
            <button type="button" className="botao secundario" onClick={() => setDescartando(false)}>
              Continuar editando
            </button>
            <button type="button" className="botao perigo" onClick={descartar}>
              Descartar {ed.alteracoes} {ed.alteracoes === 1 ? 'alteração' : 'alterações'}
            </button>
          </>
        }
      >
        <p className="texto-apoio">O fluxo volta a como estava quando o editor foi aberto.</p>
      </Dialogo>

      <Dialogo
        titulo={`Como o aluno vê o fluxo ${fluxo.nome}`}
        aberto={verComoAluno}
        aoFechar={() => setVerComoAluno(false)}
        largo
        acoes={
          <button type="button" className="botao primario" onClick={() => setVerComoAluno(false)}>
            Voltar ao editor
          </button>
        }
      >
        <VerComoAluno fluxo={fluxo} />
      </Dialogo>
    </main>
  )
}

function Numero({ valor, rotulo, apoio, classe }: { valor: number; rotulo: string; apoio: string; classe?: string }) {
  return (
    <div className={classe ? `ed-numero ${classe}` : 'ed-numero'}>
      <strong>{doisDigitos(valor)}</strong>
      <span>
        <b>{rotulo}</b>
        <small>{apoio}</small>
      </span>
    </div>
  )
}

function PainelAvisos({
  avisos,
  fluxo,
  porId,
  aoSelecionar,
  aoMover,
  aoAdicionarSemestreEMover,
  aoConfirmarExterna,
}: {
  avisos: AvisoFluxo[]
  fluxo: FluxoDetalhe
  porId: Map<number, Disciplina>
  aoSelecionar: (id: number) => void
  aoMover: (d: Disciplina, numero: number) => void
  aoAdicionarSemestreEMover: (d: Disciplina, numero: number) => void
  aoConfirmarExterna: (d: Disciplina) => void
}) {
  const ultimo = Math.max(0, ...fluxo.semestres.map((s) => s.numero))
  return (
    <section className="ed-avisos" aria-label="Avisos antes de publicar">
      <h2>
        <Icone nome="alerta" tamanho={18} /> {avisos.length} {avisos.length === 1 ? 'aviso' : 'avisos'} antes de publicar
      </h2>
      <ul>
        {avisos.map((a, i) => {
          const d = a.disciplinaId ? porId.get(a.disciplinaId) : undefined
          if (a.tipo === 'PRE_REQUISITO_FORA_DE_ORDEM' && d && a.preRequisitoId) {
            const r = porId.get(a.preRequisitoId)!
            const alvo = (r.semestre ?? 0) + 1
            return (
              <li key={i}>
                <p>
                  <button type="button" className="ed-aviso-link" onClick={() => aoSelecionar(d.id)}>
                    {d.codigo} · {d.nome}
                  </button>{' '}
                  está no {d.semestre}º semestre,{' '}
                  {r.semestre === d.semestre
                    ? `junto do seu pré-requisito ${r.codigo} (${r.nome}).`
                    : `antes do seu pré-requisito ${r.codigo} (${r.nome}), que está no ${r.semestre}º.`}
                </p>
                {/* Duas correções: trazer o pré-requisito para antes ou levar a disciplina para depois */}
                {(d.semestre ?? 0) > 1 && (
                  <button type="button" className="botao-link" onClick={() => aoMover(r, (d.semestre ?? 0) - 1)}>
                    Mover {r.codigo} de volta para o {(d.semestre ?? 0) - 1}º semestre <Icone nome="direita" tamanho={14} />
                  </button>
                )}
                {alvo <= ultimo ? (
                  <button type="button" className="botao-link" onClick={() => aoMover(d, alvo)}>
                    Mover {d.codigo} para o {alvo}º semestre <Icone nome="direita" tamanho={14} />
                  </button>
                ) : (
                  <button type="button" className="botao-link" onClick={() => aoAdicionarSemestreEMover(d, alvo)}>
                    Adicionar o {alvo}º semestre e mover {d.codigo} <Icone nome="direita" tamanho={14} />
                  </button>
                )}
              </li>
            )
          }
          if (a.tipo === 'EXTERNA_PENDENTE' && d) {
            const quem = [...porId.values()].filter((x) => x.preRequisitos.includes(d.id))
            return (
              <li key={i}>
                <p>
                  {d.codigo} veio do CSV e não existe neste fluxo
                  {quem.length > 0 && (
                    <>
                      {' '}
                      (pré-requisito de{' '}
                      {quem.map((x, j) => (
                        <span key={x.id}>
                          {j > 0 && ', '}
                          <button type="button" className="ed-aviso-link" onClick={() => aoSelecionar(x.id)}>
                            {x.codigo}
                          </button>
                        </span>
                      ))}
                      )
                    </>
                  )}
                  . Confirme que é de fora do fluxo ou corrija o pré-requisito.
                </p>
                <button type="button" className="botao-link" onClick={() => aoConfirmarExterna(d)}>
                  Confirmar como pré-requisito externo <Icone nome="direita" tamanho={14} />
                </button>
              </li>
            )
          }
          return (
            <li key={i}>
              <p>{a.tipo === 'SEM_DISCIPLINAS' ? 'O fluxo ainda não tem disciplinas obrigatórias: adicione a primeira num semestre.' : a.mensagem}</p>
            </li>
          )
        })}
      </ul>
    </section>
  )
}

/**
 * "Ver como aluno" (HU20): o fluxo como um aluno que ainda não cursou nada o veria na Matriz.
 * Disponível = sem pré-requisito; o resto fica bloqueado.
 */
function VerComoAluno({ fluxo }: { fluxo: FluxoDetalhe }) {
  const comEstado = (d: Disciplina): Disciplina => ({ ...d, estado: d.preRequisitos.length ? 'BLOQUEADA' : 'DISPONIVEL' })
  const cartao = (d: Disciplina) => (
    <CartaoDisciplina key={d.id} disciplina={comEstado(d)} esmaecida={false} aoClicar={() => {}} />
  )
  return (
    <div className="ed-ver-como-aluno">
      <p className="texto-apoio">
        Prévia para um aluno que ainda não cursou nenhuma disciplina: as disponíveis são as sem pré-requisito. A ordem dos
        cards é a do editor.
      </p>
      <div className="linhas">
        {fluxo.semestres.map((s) => (
          <div className="linha-semestre" key={s.numero}>
            <div className="rotulo-semestre">
              <h3>{s.numero}º semestre</h3>
              {s.titulo && <p>{s.titulo}</p>}
              <small>
                {s.disciplinas.length} {s.disciplinas.length === 1 ? 'disciplina' : 'disciplinas'}
              </small>
            </div>
            <div className="cartoes">{s.disciplinas.map(cartao)}</div>
          </div>
        ))}
        {fluxo.optativas.length > 0 && (
          <div className="linha-semestre optativas">
            <div className="rotulo-semestre">
              <h3>Optativas</h3>
              <p>0 de {fluxo.creditosOptativosExigidos} créditos</p>
              <small>{fluxo.optativas.length} no catálogo</small>
            </div>
            <div className="cartoes">{fluxo.optativas.map(cartao)}</div>
          </div>
        )}
      </div>
    </div>
  )
}
