import { useEffect, useState, type FormEvent } from 'react'
import { api, ErroApi } from '../../api'
import { Icone, type NomeIcone } from '../../componentes/Icone'
import type { FluxoResumo, Usuario } from '../../tipos'
import {
  CabecalhoCoordenacao,
  Contador,
  proximoSemestre,
  RodapeCoordenacao,
  semestreDeHoje,
  useCursoEFluxos,
  VIGENCIA,
} from './comum'

type Modo = 'zero' | 'duplicar' | 'csv'

/** Mesmo limite do back-end (CriacaoFluxoDtos.MAX_SEMESTRES). */
export const MAX_SEMESTRES = 30

/** Vigências do seletor: de 10 anos atrás (matrizes antigas) até 3 anos à frente. */
function vigencias() {
  const ano = new Date().getFullYear()
  const lista: string[] = []
  for (let a = ano + 3; a >= ano - 10; a--) lista.push(`${a}.2`, `${a}.1`)
  return lista
}

/** HU03: Novo fluxo — como começar (Figma, inclui "Créditos optativos exigidos", item D8). */
export function NovoFluxo({ usuario }: { usuario: Usuario }) {
  const { curso, fluxos, erro: erroCarga } = useCursoEFluxos(usuario.cursoId)
  const [modo, setModo] = useState<Modo>('zero')
  const [baseId, setBaseId] = useState<number | null>(null)
  const inicial = proximoSemestre(semestreDeHoje())
  const [nome, setNome] = useState(inicial)
  const [vigencia, setVigencia] = useState(inicial)
  const [semestres, setSemestres] = useState(8)
  const [optativos, setOptativos] = useState(0)
  const [enviando, setEnviando] = useState(false)
  const [erro, setErro] = useState<ErroApi | null>(null)

  // Sugestões a partir do fluxo vigente: a base para duplicar e os números da matriz atual
  useEffect(() => {
    if (!fluxos?.length) return
    const referencia = fluxos.find((f) => f.rotulo === 'VIGENTE') ?? fluxos[0]
    setBaseId(referencia.id)
    setSemestres(referencia.quantidadeSemestres || 8)
    setOptativos(referencia.creditosOptativosExigidos)
  }, [fluxos])

  const base = fluxos?.find((f) => f.id === baseId)
  const nomeLimpo = nome.trim()
  const nomeEmUso = !!fluxos?.some((f) => f.nome === nomeLimpo)
  const erroNome =
    erro?.doCampo('nome') ??
    (nomeEmUso ? 'Já existe um fluxo com esse nome neste curso' : nomeLimpo.length > 20 ? 'No máximo 20 caracteres' : undefined)
  const valido =
    !!usuario.cursoId &&
    nomeLimpo !== '' &&
    !erroNome &&
    VIGENCIA.test(vigencia) &&
    semestres >= 1 &&
    optativos >= 0 &&
    (modo !== 'duplicar' || !!base)

  function escolherBase(fluxo: FluxoResumo) {
    setBaseId(fluxo.id)
    setSemestres(fluxo.quantidadeSemestres || 8)
    setOptativos(fluxo.creditosOptativosExigidos)
  }

  async function continuar(e: FormEvent) {
    e.preventDefault()
    if (!valido || !usuario.cursoId) return
    if (modo === 'csv') {
      const parametros = new URLSearchParams({
        nome: nomeLimpo,
        vigencia,
        semestres: String(semestres),
        optativos: String(optativos),
      })
      window.location.hash = `#/fluxos/importar?${parametros}`
      return
    }
    setEnviando(true)
    setErro(null)
    try {
      const criado = await api.criarFluxo(usuario.cursoId, {
        nome: nomeLimpo,
        vigenciaInicio: vigencia,
        quantidadeSemestres: semestres,
        creditosOptativosExigidos: optativos,
        baseFluxoId: modo === 'duplicar' ? (base?.id ?? undefined) : undefined,
      })
      // Até o editor visual (T08) existir, volta ao painel com o rascunho na lista
      window.location.hash = `#/painel?criado=${encodeURIComponent(criado.nome)}`
    } catch (falha) {
      setErro(falha instanceof ErroApi ? falha : new ErroApi(0, 'Não foi possível criar o fluxo'))
      setEnviando(false)
    }
  }

  const erroGeral = erro && !erro.doCampo('nome') ? erro : null

  return (
    <main className="pagina coord">
      <CabecalhoCoordenacao
        curso={curso}
        titulo="Novo fluxo"
        texto="Escolha como começar. Em qualquer opção, a matriz é montada e ajustada no editor visual — o CSV não é obrigatório."
        voltar={{ href: '#/painel', rotulo: 'Painel do coordenador' }}
      />

      <form onSubmit={continuar} noValidate>
        <h2 className="coord-passo">
          <span>1</span> Como deseja começar?
        </h2>
        <div className="coord-opcoes" role="radiogroup" aria-label="Como deseja começar">
          <Opcao
            modo="zero"
            atual={modo}
            aoEscolher={setModo}
            icone="lapis"
            titulo="Começar do zero"
            recomendado
            texto="Crie os semestres e adicione as disciplinas direto no fluxograma, no mesmo formato que o aluno vê."
            rodape={<span>Editor visual em branco</span>}
          />
          <Opcao
            modo="duplicar"
            atual={modo}
            aoEscolher={setModo}
            icone="duplicar"
            titulo="Duplicar um fluxo"
            texto="Parta de uma matriz já cadastrada e altere só o que mudou: mova, inclua ou remova disciplinas."
            rodape={
              fluxos?.length ? (
                <label className="coord-base">
                  <span>Base:</span>
                  <select
                    value={baseId ?? ''}
                    onChange={(e) => {
                      const escolhido = fluxos.find((f) => f.id === Number(e.target.value))
                      if (escolhido) escolherBase(escolhido)
                      setModo('duplicar')
                    }}
                    aria-label="Fluxo base"
                  >
                    {fluxos.map((f) => (
                      <option key={f.id} value={f.id}>
                        Matriz {f.nome} · Fluxo {f.vigenciaInicio}
                      </option>
                    ))}
                  </select>
                </label>
              ) : (
                <span>Nenhum fluxo cadastrado para duplicar</span>
              )
            }
            desabilitado={fluxos?.length === 0}
          />
          <Opcao
            modo="csv"
            atual={modo}
            aoEscolher={setModo}
            icone="arquivo-texto"
            titulo="Importar CSV"
            texto="Opcional. Use uma planilha para preencher o fluxograma de uma vez; os ajustes depois são feitos no editor."
            rodape={<span>Modelo CSV com coluna "semestre"</span>}
          />
        </div>

        <h2 className="coord-passo">
          <span>2</span> Identificação do fluxo
        </h2>
        <div className="coord-identificacao">
          <div className={erroNome ? 'campo com-erro' : 'campo'}>
            <label htmlFor="nome-fluxo">Nome do fluxo *</label>
            <input
              id="nome-fluxo"
              className="coord-mono"
              value={nome}
              maxLength={20}
              onChange={(e) => {
                setNome(e.target.value)
                setErro(null)
              }}
              aria-invalid={!!erroNome}
              required
            />
            {erroNome ? <span className="erro-campo">{erroNome}</span> : <small>Ano e semestre de início da matriz.</small>}
          </div>
          <div className="campo">
            <label htmlFor="curso-fluxo">Curso</label>
            <select id="curso-fluxo" value={curso?.id ?? ''} disabled>
              <option value={curso?.id ?? ''}>{curso?.nome ?? 'Carregando…'}</option>
            </select>
          </div>
          <div className="campo">
            <label htmlFor="vigencia-fluxo">Vigência a partir de</label>
            <select
              id="vigencia-fluxo"
              value={vigencia}
              onChange={(e) => {
                // O nome acompanha a vigência enquanto o coordenador não escolher outro
                if (nome === vigencia) setNome(e.target.value)
                setVigencia(e.target.value)
              }}
            >
              {vigencias().map((v) => (
                <option key={v}>{v}</option>
              ))}
            </select>
          </div>
          <div className="campo">
            <label htmlFor="semestres-fluxo">Semestres iniciais</label>
            <Contador id="semestres-fluxo" valor={semestres} aoMudar={setSemestres} minimo={1} maximo={MAX_SEMESTRES} />
            <small>
              {modo === 'csv'
                ? 'Os semestres vêm do arquivo; este número só acrescenta semestres vazios no fim.'
                : 'Dá para adicionar ou remover semestres no editor.'}
            </small>
          </div>
          <div className="campo">
            <label htmlFor="optativos-fluxo">Créditos optativos exigidos</label>
            <Contador id="optativos-fluxo" valor={optativos} aoMudar={setOptativos} minimo={0} maximo={999} />
            <small>Somados às obrigatórias, formam o total exigido.</small>
          </div>
        </div>

        {(erroCarga || erroGeral) && (
          <div className="alerta erro" role="alert">
            {erroCarga ?? erroGeral?.message}
            {erroGeral && erroGeral.detalhes.length > 0 && (
              <ul>
                {erroGeral.detalhes.map((d, i) => (
                  <li key={i}>{d.mensagem}</li>
                ))}
              </ul>
            )}
          </div>
        )}

        <div className="coord-acoes">
          <p>O fluxo nasce como rascunho e só fica visível para os alunos depois de publicado.</p>
          <a className="botao secundario" href="#/painel">
            Cancelar
          </a>
          <button className="botao primario" type="submit" disabled={!valido || enviando}>
            {enviando ? 'Criando…' : modo === 'csv' ? 'Escolher arquivo' : 'Abrir editor'}
            <Icone nome="direita" tamanho={16} />
          </button>
        </div>
      </form>

      <RodapeCoordenacao />
    </main>
  )
}

function Opcao({
  modo,
  atual,
  aoEscolher,
  icone,
  titulo,
  texto,
  rodape,
  recomendado = false,
  desabilitado = false,
}: {
  modo: Modo
  atual: Modo
  aoEscolher: (m: Modo) => void
  icone: NomeIcone
  titulo: string
  texto: string
  rodape: React.ReactNode
  recomendado?: boolean
  desabilitado?: boolean
}) {
  const escolhida = modo === atual
  return (
    <div
      className={['coord-opcao', escolhida && 'escolhida', desabilitado && 'desabilitada'].filter(Boolean).join(' ')}
      role="radio"
      aria-checked={escolhida}
      aria-disabled={desabilitado}
      tabIndex={desabilitado ? -1 : 0}
      onClick={(e) => {
        // O seletor de base fica dentro do cartão e não deve só marcar a opção
        if (!desabilitado && !(e.target instanceof HTMLSelectElement)) aoEscolher(modo)
      }}
      onKeyDown={(e) => {
        if (!desabilitado && (e.key === ' ' || e.key === 'Enter') && e.target === e.currentTarget) {
          e.preventDefault()
          aoEscolher(modo)
        }
      }}
    >
      <span className="coord-opcao-topo">
        <span className={escolhida ? 'coord-icone claro' : 'coord-icone'}>
          <Icone nome={icone} />
        </span>
        <span className="coord-radio" aria-hidden />
      </span>
      <h3>
        {titulo}
        {recomendado && <span className="coord-recomendado">Recomendado</span>}
      </h3>
      <p>{texto}</p>
      <div className="coord-opcao-rodape">{rodape}</div>
    </div>
  )
}
