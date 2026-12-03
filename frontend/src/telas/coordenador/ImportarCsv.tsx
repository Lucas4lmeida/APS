import { useRef, useState, type DragEvent, type FormEvent } from 'react'
import { api, ErroApi } from '../../api'
import { Icone } from '../../componentes/Icone'
import { lerParametro } from '../../navegacao'
import type { DetalheErro, LinhaPrevia, PreviaImportacao, Usuario } from '../../tipos'
import { MAX_SEMESTRES } from './NovoFluxo'
import { CabecalhoCoordenacao, proximoSemestre, RodapeCoordenacao, semestreDeHoje, useCursoEFluxos, VIGENCIA } from './comum'

/** Mesmo limite do back-end (spring.servlet.multipart.max-file-size). */
const TAMANHO_MAXIMO = 5 * 1024 * 1024
const POR_PAGINA = 6
const PREFIXO_EXTERNO = 'EXT:'
const COLUNAS = 'codigo; nome; semestre; creditos; carga_horaria; pre_requisitos; optativa'

/** Dados da identificação vindos da tela Novo fluxo (?nome=&vigencia=&semestres=&optativos=). */
function lerIdentificacao() {
  const vigencia = lerParametro('vigencia') ?? ''
  const semestres = Number(lerParametro('semestres'))
  const optativos = Number(lerParametro('optativos'))
  const padrao = proximoSemestre(semestreDeHoje())
  return {
    nome: lerParametro('nome') ?? padrao,
    vigencia: VIGENCIA.test(vigencia) ? vigencia : padrao,
    semestres: semestres >= 1 && semestres <= MAX_SEMESTRES ? semestres : undefined,
    optativos: optativos >= 0 ? optativos : 0,
  }
}

function plural(n: number, um: string, varios: string) {
  return `${n} ${n === 1 ? um : varios}`
}

function tamanho(bytes: number) {
  return bytes < 1024 ? `${bytes} B` : bytes < 1024 * 1024 ? `${Math.round(bytes / 1024)} KB` : `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

/** HU03: Importar CSV, com pré-visualização e erros por linha (Figma, coluna "Carga horária", item D12). */
export function ImportarCsv({ usuario }: { usuario: Usuario }) {
  const { curso, fluxos } = useCursoEFluxos(usuario.cursoId)
  const [identificacao] = useState(lerIdentificacao)
  const [nome, setNome] = useState(identificacao.nome)
  const [arquivo, setArquivo] = useState<File | null>(null)
  const [previa, setPrevia] = useState<PreviaImportacao | null>(null)
  const [erroArquivo, setErroArquivo] = useState<string | null>(null)
  const [validando, setValidando] = useState(false)
  const [arrastando, setArrastando] = useState(false)
  const [pagina, setPagina] = useState(0)
  const [enviando, setEnviando] = useState(false)
  const [erroEnvio, setErroEnvio] = useState<ErroApi | null>(null)
  const seletor = useRef<HTMLInputElement>(null)

  async function escolher(novo: File | undefined) {
    if (!novo || !usuario.cursoId) return
    setArquivo(novo)
    setPrevia(null)
    setErroEnvio(null)
    setErroArquivo(null)
    if (!novo.name.toLowerCase().endsWith('.csv')) {
      setErroArquivo('Envie um arquivo .csv (na planilha: Salvar como → CSV UTF-8).')
      return
    }
    if (novo.size > TAMANHO_MAXIMO) {
      setErroArquivo('Arquivo maior que o limite de 5 MB.')
      return
    }
    setValidando(true)
    try {
      const resultado = await api.validarCsv(usuario.cursoId, novo)
      setPrevia(resultado)
      setPagina(paginaDoPrimeiroProblema(resultado))
    } catch (e) {
      setErroArquivo(e instanceof ErroApi ? [e.message, ...e.detalhes.map((d) => d.mensagem)].join('. ') : 'Erro ao validar o arquivo')
    } finally {
      setValidando(false)
    }
  }

  function soltar(e: DragEvent) {
    e.preventDefault()
    setArrastando(false)
    escolher(e.dataTransfer.files[0])
  }

  const nomeLimpo = nome.trim()
  const erroNome =
    erroEnvio?.doCampo('nome') ??
    (fluxos?.some((f) => f.nome === nomeLimpo)
      ? 'Já existe um fluxo com esse nome neste curso'
      : nomeLimpo === ''
        ? 'Informe o nome do fluxo'
        : undefined)
  const podeAbrir = !!previa?.podeImportar && !erroNome && !!arquivo && !enviando

  async function importar(e: FormEvent) {
    e.preventDefault()
    if (!podeAbrir || !arquivo || !usuario.cursoId) return
    setEnviando(true)
    setErroEnvio(null)
    try {
      const criado = await api.importarFluxo(
        usuario.cursoId,
        {
          nome: nomeLimpo,
          vigenciaInicio: identificacao.vigencia,
          quantidadeSemestres: identificacao.semestres,
          creditosOptativosExigidos: identificacao.optativos,
        },
        arquivo,
      )
      // Até o editor visual (T08) existir, volta ao painel com o rascunho na lista
      window.location.hash = `#/painel?criado=${encodeURIComponent(criado.nome)}`
    } catch (falha) {
      setErroEnvio(falha instanceof ErroApi ? falha : new ErroApi(0, 'Não foi possível importar o fluxo'))
      setEnviando(false)
    }
  }

  const problemas = previa ? linhasComProblema(previa) : new Set<number>()
  const codigos = new Set(previa?.disciplinas.map((d) => d.codigo))
  const totalPaginas = previa ? Math.max(1, Math.ceil(previa.disciplinas.length / POR_PAGINA)) : 1
  const visiveis = previa?.disciplinas.slice(pagina * POR_PAGINA, (pagina + 1) * POR_PAGINA) ?? []
  const validas = previa ? previa.totalLinhas - problemas.size : 0
  const quantidadeProblemas = previa ? previa.erros.length + previa.avisos.length : 0

  return (
    <main className="pagina coord">
      <CabecalhoCoordenacao
        curso={curso}
        titulo="Importar CSV"
        texto="Opcional: importe uma planilha para preencher o fluxograma de uma vez. Depois, revise e ajuste tudo no editor visual."
        voltar={{ href: '#/fluxos', rotulo: 'Novo fluxo' }}
      />

      <form onSubmit={importar} noValidate>
        <div className="coord-importacao">
          <section className="coord-cartao">
            <h2>Arquivo da matriz</h2>
            <div
              className={arrastando ? 'coord-soltar arrastando' : 'coord-soltar'}
              onDragOver={(e) => {
                e.preventDefault()
                setArrastando(true)
              }}
              onDragLeave={() => setArrastando(false)}
              onDrop={soltar}
            >
              <span className="coord-seta">
                <Icone nome="nuvem" tamanho={24} />
              </span>
              <strong>Arraste o arquivo CSV até aqui</strong>
              <small>ou selecione um arquivo · até 5 MB · UTF-8</small>
              <button type="button" className="botao secundario" onClick={() => seletor.current?.click()}>
                Selecionar arquivo
              </button>
              <input
                ref={seletor}
                type="file"
                accept=".csv,text/csv"
                hidden
                aria-label="Arquivo CSV da matriz"
                onChange={(e) => {
                  escolher(e.target.files?.[0])
                  e.target.value = ''
                }}
              />
            </div>
            {arquivo && (
              <div className="coord-arquivo">
                <Icone nome="arquivo-texto" tamanho={20} />
                <span>
                  <code>{arquivo.name}</code>
                  <small>
                    {tamanho(arquivo.size)}
                    {validando && ' · validando…'}
                    {previa && ` · ${plural(previa.totalLinhas, 'linha de disciplina lida', 'linhas de disciplinas lidas')}`}
                  </small>
                </span>
                <button type="button" className="botao-link" onClick={() => seletor.current?.click()}>
                  Substituir
                </button>
              </div>
            )}
            {erroArquivo && (
              <p className="alerta erro" role="alert">
                {erroArquivo}
              </p>
            )}
          </section>

          <section className="coord-cartao">
            <h2>Identificação do fluxo</h2>
            <div className={erroNome ? 'campo com-erro' : 'campo'}>
              <label htmlFor="nome-importacao">Nome do fluxo *</label>
              <input
                id="nome-importacao"
                className="coord-mono"
                value={nome}
                maxLength={20}
                onChange={(e) => {
                  setNome(e.target.value)
                  setErroEnvio(null)
                }}
                aria-invalid={!!erroNome}
              />
              {erroNome ? (
                <span className="erro-campo">{erroNome}</span>
              ) : (
                <small>Use o ano e o semestre de início da matriz.</small>
              )}
            </div>
            <p className="coord-apoio">
              {curso?.nome ?? ' '} · vigência {identificacao.vigencia} ·{' '}
              {plural(identificacao.optativos, 'crédito optativo exigido', 'créditos optativos exigidos')}
            </p>
            <hr />
            <h3>Colunas obrigatórias do CSV</h3>
            <p className="coord-colunas">{COLUNAS}</p>
            <a className="coord-baixar" href="/modelo-fluxo.csv" download="modelo-fluxo.csv">
              Baixar modelo CSV <Icone nome="baixo" tamanho={14} />
            </a>
          </section>
        </div>

        {previa && quantidadeProblemas > 0 && <QuadroProblemas previa={previa} />}

        {previa && previa.disciplinas.length > 0 && (
          <>
            <div className="coord-lista-topo">
              <h2>Pré-visualização das disciplinas</h2>
              <span className={problemas.size ? 'selo coord-selo-erro' : 'selo selo-vigente'}>
                {plural(validas, 'válida', 'válidas')}
                {problemas.size > 0 && ` · ${problemas.size} com erro`}
              </span>
            </div>
            <div className="coord-tabela" role="table" aria-label="Disciplinas lidas do CSV">
              <div className="coord-tabela-linha cabecalho" role="row">
                {['Código', 'Nome', 'Semestre', 'Créditos', 'Carga horária', 'Pré-requisitos', 'Optativa'].map((c) => (
                  <span role="columnheader" key={c}>
                    {c}
                  </span>
                ))}
              </div>
              {visiveis.map((d) => (
                <LinhaTabela key={d.linha} disciplina={d} codigos={codigos} comProblema={problemas.has(d.linha)} />
              ))}
              <div className="coord-tabela-rodape">
                <span>
                  Linhas {pagina * POR_PAGINA + 1}–{Math.min((pagina + 1) * POR_PAGINA, previa.disciplinas.length)} de{' '}
                  {plural(previa.disciplinas.length, 'disciplina', 'disciplinas')} · página {pagina + 1} de {totalPaginas}
                </span>
                <span className="coord-paginas">
                  <button type="button" className="botao-link" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>
                    <Icone nome="esquerda" tamanho={14} /> Anterior
                  </button>
                  <button
                    type="button"
                    className="botao-link"
                    disabled={pagina >= totalPaginas - 1}
                    onClick={() => setPagina(pagina + 1)}
                  >
                    Próxima <Icone nome="direita" tamanho={14} />
                  </button>
                </span>
              </div>
            </div>
          </>
        )}

        {erroEnvio && !erroEnvio.doCampo('nome') && (
          <div className="alerta erro" role="alert">
            {erroEnvio.message}
            {erroEnvio.detalhes.length > 0 && (
              <ul>
                {erroEnvio.detalhes.map((d, i) => (
                  <li key={i}>{d.linha ? `Linha ${d.linha}: ${d.mensagem}` : d.mensagem}</li>
                ))}
              </ul>
            )}
          </div>
        )}

        <div className="coord-acoes">
          <p className={previa && quantidadeProblemas ? 'coord-texto-erro' : undefined}>{resumo(previa, arquivo)}</p>
          <a className="botao secundario" href="#/painel">
            Cancelar
          </a>
          <button className="botao primario" type="submit" disabled={!podeAbrir}>
            {enviando ? 'Importando…' : 'Abrir no editor'}
            <Icone nome="direita" tamanho={16} />
          </button>
        </div>
      </form>

      <RodapeCoordenacao />
    </main>
  )
}

function resumo(previa: PreviaImportacao | null, arquivo: File | null) {
  if (!arquivo || !previa) return 'Selecione o arquivo CSV da matriz.'
  if (previa.erros.length) {
    return `${plural(previa.erros.length, 'erro encontrado', 'erros encontrados')} — corrija no arquivo e envie de novo.`
  }
  if (previa.avisos.length) {
    return `${plural(previa.avisos.length, 'erro encontrado', 'erros encontrados')} — corrija no arquivo ou ajuste direto no editor visual.`
  }
  return `${plural(previa.disciplinas.length, 'disciplina pronta', 'disciplinas prontas')} para importar.`
}

/** Linhas de disciplina (a partir da 2) com erro ou pré-requisito não encontrado. */
function linhasComProblema(previa: PreviaImportacao) {
  return new Set(
    [...previa.erros, ...previa.avisos].map((d) => d.linha).filter((l): l is number => l !== undefined && l > 1),
  )
}

function paginaDoPrimeiroProblema(previa: PreviaImportacao) {
  const problemas = linhasComProblema(previa)
  const indice = previa.disciplinas.findIndex((d) => problemas.has(d.linha))
  return indice < 0 ? 0 : Math.floor(indice / POR_PAGINA)
}

/** Pré-requisito do arquivo que não está nele (o back-end devolve como aviso). */
function faltando(requisito: string, codigos: Set<string>) {
  return !requisito.startsWith(PREFIXO_EXTERNO) && !codigos.has(requisito)
}

function QuadroProblemas({ previa }: { previa: PreviaImportacao }) {
  const codigos = new Set(previa.disciplinas.map((d) => d.codigo))
  const porLinha = new Map(previa.disciplinas.map((d) => [d.linha, d]))

  if (previa.erros.length) {
    return (
      <div className="coord-problemas" role="alert">
        <Icone nome="alerta" tamanho={20} />
        <div>
          <strong>Erro de importação · {plural(previa.erros.length, 'erro no arquivo', 'erros no arquivo')}</strong>
          <ul>
            {previa.erros.slice(0, 8).map((e, i) => (
              <li key={i}>{textoDoErro(e)}</li>
            ))}
            {previa.erros.length > 8 && <li>e mais {previa.erros.length - 8}.</li>}
          </ul>
          <p>Nenhuma disciplina foi cadastrada ainda. Corrija no CSV e envie de novo.</p>
        </div>
      </div>
    )
  }

  // Só pré-requisitos não encontrados: dá para importar e ajustar no editor
  const itens = previa.avisos.map((aviso) => {
    const disciplina = aviso.linha ? porLinha.get(aviso.linha) : undefined
    const ausentes = disciplina?.preRequisitos.filter((r) => faltando(r, codigos)) ?? []
    return { aviso, disciplina, ausentes }
  })
  const primeira = itens[0]?.disciplina
  return (
    <div className="coord-problemas" role="alert">
      <Icone nome="alerta" tamanho={20} />
      <div>
        <strong>
          Erro de importação ·{' '}
          {plural(previa.avisos.length, 'pré-requisito não encontrado', 'pré-requisitos não encontrados')}
        </strong>
        <ul>
          {itens.slice(0, 8).map(({ aviso, disciplina, ausentes }, i) => (
            <li key={i}>
              {disciplina && ausentes.length
                ? `Linha ${aviso.linha}: ${disciplina.codigo} referencia ${ausentes.join(', ')}, que não ${ausentes.length === 1 ? 'existe' : 'existem'} neste arquivo.`
                : textoDoErro(aviso)}
              {i === 0 && ' Nenhuma disciplina foi cadastrada ainda.'}
            </li>
          ))}
          {itens.length > 8 && <li>e mais {itens.length - 8}.</li>}
        </ul>
        <p>
          Corrija no CSV e envie de novo, ou abra no editor e ajuste{' '}
          {itens.length === 1 && primeira ? `o pré-requisito de ${primeira.codigo}` : 'os pré-requisitos'} por lá.
        </p>
      </div>
    </div>
  )
}

function textoDoErro(e: DetalheErro) {
  return e.linha ? `Linha ${e.linha}${e.campo ? ` (${e.campo})` : ''}: ${e.mensagem}` : (e.mensagem ?? '')
}

function LinhaTabela({
  disciplina: d,
  codigos,
  comProblema,
}: {
  disciplina: LinhaPrevia
  codigos: Set<string>
  comProblema: boolean
}) {
  const ausente = d.preRequisitos.some((r) => faltando(r, codigos))
  return (
    <div className={comProblema ? 'coord-tabela-linha com-erro' : 'coord-tabela-linha'} role="row">
      <span role="cell" className="coord-mono">
        {d.codigo}
      </span>
      <span role="cell">{d.nome}</span>
      <span role="cell" className="coord-mono">
        {d.optativa ? '99' : `${d.semestre}º`}
      </span>
      <span role="cell" className="coord-mono">
        {d.creditos}
      </span>
      <span role="cell" className="coord-mono">
        {d.cargaHoraria} h
      </span>
      <span role="cell" className="coord-mono coord-requisitos">
        <span>
          {d.preRequisitos.length === 0
            ? '—'
            : d.preRequisitos.map((r, i) => (
                <span key={r} className={faltando(r, codigos) ? 'coord-ausente' : undefined}>
                  {i > 0 && ', '}
                  {r.startsWith(PREFIXO_EXTERNO) ? `${r.slice(PREFIXO_EXTERNO.length)} (externo)` : r}
                  {faltando(r, codigos) && ' · não encontrado'}
                </span>
              ))}
        </span>
        {ausente && (
          <span className="coord-ausente" title="Pré-requisito não encontrado neste arquivo">
            <Icone nome="alerta" tamanho={16} />
          </span>
        )}
      </span>
      <span role="cell">{d.optativa ? 'Sim' : 'Não'}</span>
    </div>
  )
}
