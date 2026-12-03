import { useEffect, useState } from 'react'
import { api, ErroApi } from '../api'
import { Dialogo } from '../componentes/Dialogo'
import { hrefDe, lerParametro } from '../navegacao'
import { NOME_ROTULO } from '../rotulos'
import type { FluxoResumo, SimulacaoTroca, Usuario } from '../tipos'

function mensagem(e: unknown, padrao: string) {
  return e instanceof ErroApi ? e.message : padrao
}

/** HU12 e HU13: simular a troca para outro fluxo publicado do curso e confirmar (Figma "Simulação de troca de fluxo"). */
export function TrocaDeFluxo({ usuario, aoTrocar }: { usuario: Usuario; aoTrocar: (fluxoId: number) => void }) {
  const [curso, setCurso] = useState<string | null>(null)
  const [atual, setAtual] = useState<{ nome: string; cursadas: number; marcadas: number } | null>(null)
  const [opcoes, setOpcoes] = useState<FluxoResumo[] | null>(null)
  const [escolhido, setEscolhido] = useState<number | null>(null)
  const [simulacao, setSimulacao] = useState<SimulacaoTroca | null>(null)
  const [erro, setErro] = useState<string | null>(null)
  const [confirmando, setConfirmando] = useState(false)
  const [trocando, setTrocando] = useState(false)
  const [erroTroca, setErroTroca] = useState<string | null>(null)

  useEffect(() => {
    api
      .fluxograma(usuario.id)
      .then(async (fluxograma) => {
        setCurso(fluxograma.fluxo.curso.nome)
        setAtual({
          nome: fluxograma.fluxo.nome,
          cursadas: fluxograma.resumo.cursadas,
          marcadas: fluxograma.resumo.cursadas + fluxograma.resumo.cursando,
        })
        // HU12: fluxos publicados do mesmo curso, diferentes do atual, inclusive em prévia.
        const lista = (await api.fluxos(fluxograma.fluxo.curso.id)).filter(
          (f) => f.status === 'PUBLICADO' && f.id !== fluxograma.fluxo.id,
        )
        setOpcoes(lista)
        // Vindo da Simulação (#/troca-de-fluxo?fluxo=3), abre no fluxo dela.
        const pedido = Number(lerParametro('fluxo'))
        setEscolhido(lista.find((f) => f.id === pedido)?.id ?? lista[0]?.id ?? null)
      })
      .catch((e) => setErro(mensagem(e, 'Erro ao carregar os fluxos do curso')))
  }, [usuario.id])

  useEffect(() => {
    if (escolhido == null) return
    setSimulacao(null)
    api
      .simularTroca(usuario.id, escolhido)
      .then(setSimulacao)
      .catch((e) => setErro(mensagem(e, 'Erro ao simular a troca')))
  }, [usuario.id, escolhido])

  async function confirmar() {
    if (escolhido == null) return
    setTrocando(true)
    setErroTroca(null)
    try {
      await api.confirmarTroca(usuario.id, escolhido)
      aoTrocar(escolhido)
      window.location.hash = hrefDe('matriz')
    } catch (e) {
      setErroTroca(mensagem(e, 'Não foi possível confirmar a troca'))
    } finally {
      setTrocando(false)
    }
  }

  const cabecalho = (
    <div className="cabecalho-pagina">
      <div>
        {curso && <p className="sobretitulo">{curso}</p>}
        <h1>Um novo fluxo, outras possibilidades.</h1>
        <p className="texto-apoio">Compare matrizes e entenda o que seu histórico já leva para o próximo caminho.</p>
      </div>
    </div>
  )

  if (erro) {
    return (
      <main className="pagina troca">
        {cabecalho}
        <p className="alerta erro" role="alert">
          {erro}
        </p>
      </main>
    )
  }
  if (!opcoes || !atual) {
    return (
      <main className="pagina troca">
        <p className="carregando">Carregando…</p>
      </main>
    )
  }
  if (opcoes.length === 0) {
    return (
      <main className="pagina troca">
        {cabecalho}
        <p className="texto-apoio">
          Não há outro fluxo publicado no seu curso para simular. Quando a coordenação publicar uma nova matriz, ela
          aparece aqui.
        </p>
      </main>
    )
  }

  const s = simulacao
  const obrigatorias = s ? s.fluxoSimulado.semestres.reduce((n, sem) => n + sem.disciplinas.length, 0) : 0
  const aproveitadasObrigatorias = s ? s.aproveitadas.filter((a) => a.disciplina.tipo === 'OBRIGATORIA').length : 0
  const percentual = obrigatorias ? Math.floor((100 * aproveitadasObrigatorias) / obrigatorias) : 0
  const semEquivalencia = s?.semEquivalencia.length ?? 0
  const marcadas = atual.marcadas

  return (
    <main className="pagina troca">
      {cabecalho}

      <section className="troca-fluxos">
        <div>
          <small>Seu fluxo atual</small>
          <strong>
            {curso} · Matriz {atual.nome}
          </strong>
          <small>
            {atual.cursadas} {atual.cursadas === 1 ? 'disciplina cursada' : 'disciplinas cursadas'}
          </small>
        </div>
        <span className="troca-seta" aria-hidden>
          →
        </span>
        <label className="troca-escolha">
          <small>Fluxo alternativo a simular</small>
          <select value={escolhido ?? ''} onChange={(e) => setEscolhido(Number(e.target.value))}>
            {opcoes.map((f) => (
              <option key={f.id} value={f.id}>
                {curso} · Matriz {f.nome} ({NOME_ROTULO[f.rotulo].toLowerCase()})
              </option>
            ))}
          </select>
        </label>
        {s?.fluxoSimulado.rotulo === 'PREVIA' && (
          <span className="selo selo-previa">Prévia liberada pela coordenação · não altera seu vínculo</span>
        )}
      </section>

      {!s ? (
        <p className="carregando">Simulando…</p>
      ) : (
        <>
          <section className="troca-resumo">
            <span className="troca-numero">{s.pendentes.length}</span>
            <div>
              <h2>{s.pendentes.length === 1 ? 'disciplina faltaria' : 'disciplinas faltariam'} neste novo fluxo</h2>
              <p className="texto-apoio">
                {obrigatorias} obrigatórias na matriz {s.fluxoSimulado.nome} − {aproveitadasObrigatorias} aproveitadas
                = {s.pendentes.length} a cursar. As optativas seguem o catálogo do semestre 99.
              </p>
            </div>
            <div className="troca-progresso">
              <span className="numeros">
                {aproveitadasObrigatorias} / {obrigatorias}
              </span>
              <span className="barra" aria-hidden>
                <span style={{ width: `${percentual}%` }} />
              </span>
              <small>{percentual}% da matriz já aproveitada</small>
            </div>
          </section>

          <div className="troca-colunas">
            <section className="troca-lista aproveitadas">
              <header>
                <div>
                  <h2>Aproveitadas por equivalência</h2>
                  <p>
                    {semEquivalencia === 0
                      ? `Todas as ${marcadas} marcadas têm equivalência na matriz ${s.fluxoSimulado.nome}.`
                      : `${semEquivalencia} de ${marcadas} marcadas não têm equivalência na matriz ${s.fluxoSimulado.nome}.`}
                  </p>
                </div>
                <span className="contagem">{s.aproveitadas.length}</span>
              </header>
              {s.aproveitadas.length === 0 ? (
                <p className="troca-vazio">Nenhuma disciplina marcada tem equivalência neste fluxo.</p>
              ) : (
                <ul>
                  {s.aproveitadas.map((a) => (
                    <li key={a.disciplina.id}>
                      <span className="marca ok" aria-hidden>
                        ✓
                      </span>
                      <span className="codigo">{a.disciplina.codigo}</span>
                      <span className="nome">{a.disciplina.nome}</span>
                      {a.situacao === 'CURSANDO' && <span className="selo mini estado-cursando">Cursando</span>}
                      {!a.porEquivalencia && <span className="selo mini neutro">Pré-requisito externo</span>}
                    </li>
                  ))}
                </ul>
              )}
            </section>

            <div className="troca-direita">
              <section className="troca-lista pendentes">
                <header>
                  <div>
                    <h2>Precisaria cursar do zero</h2>
                    <p>
                      {s.pendentes.length}{' '}
                      {s.pendentes.length === 1
                        ? 'obrigatória sem aproveitamento no histórico.'
                        : 'obrigatórias sem aproveitamento no histórico.'}
                    </p>
                  </div>
                  <span className="contagem">{s.pendentes.length}</span>
                </header>
                {s.pendentes.length === 0 ? (
                  <p className="troca-vazio">Todas as obrigatórias deste fluxo já estão aproveitadas.</p>
                ) : (
                  <ul>
                    {s.pendentes.map((d) => (
                      <li key={d.id}>
                        <span className="marca" aria-hidden>
                          −
                        </span>
                        <span className="codigo">{d.codigo}</span>
                        <span className="nome">{d.nome}</span>
                      </li>
                    ))}
                  </ul>
                )}
              </section>

              <section className="troca-explicacao">
                <h2>O que muda no seu planejamento?</h2>
                <p>
                  As disciplinas aproveitadas não precisam ser cursadas novamente. As pendências serão distribuídas nos
                  próximos semestres, respeitando pré-requisitos e ofertas.
                </p>
                <p>
                  As optativas não entram nesta conta: ficam no catálogo (semestre 99) e são escolhidas depois. As
                  equivalências aplicadas são as cadastradas pela coordenação.
                </p>
              </section>
            </div>
          </div>

          <div className="troca-rodape">
            <p className="texto-apoio">
              A simulação não muda o seu fluxo. Ao confirmar a troca, o sistema mostra antes as cursadas sem equivalência
              {semEquivalencia === 0 ? ' (aqui, todas têm)' : ` (aqui, ${semEquivalencia})`} e só depois passa a
              acompanhar você no novo fluxo.
            </p>
            <div className="troca-acoes">
              <a className="botao secundario" href={`${hrefDe('simulacao')}?fluxo=${s.fluxoSimulado.id}`}>
                Iniciar planejamento neste fluxo
              </a>
              <button type="button" className="botao primario" onClick={() => setConfirmando(true)}>
                Confirmar troca de fluxo
              </button>
            </div>
          </div>

          <Dialogo
            titulo={`Trocar para a matriz ${s.fluxoSimulado.nome}?`}
            aberto={confirmando}
            aoFechar={() => setConfirmando(false)}
            acoes={
              <>
                <button type="button" className="botao discreto" onClick={() => setConfirmando(false)}>
                  Cancelar
                </button>
                <button type="button" className="botao primario" disabled={trocando} onClick={() => void confirmar()}>
                  Confirmar troca
                </button>
              </>
            }
          >
            {semEquivalencia === 0 ? (
              <p className="texto-apoio">
                Todas as disciplinas que você marcou têm equivalência no novo fluxo e aparecem lá como cursadas (ou
                cursando).
              </p>
            ) : (
              <>
                <p className="texto-apoio">
                  {semEquivalencia === 1
                    ? 'Esta disciplina marcada não tem equivalência no novo fluxo e não vai junto:'
                    : `Estas ${semEquivalencia} disciplinas marcadas não têm equivalência no novo fluxo e não vão junto:`}
                </p>
                <ul className="troca-perdidas">
                  {s.semEquivalencia.map(({ disciplina, situacao }) => (
                    <li key={disciplina.id}>
                      <span className="codigo">{disciplina.codigo}</span> {disciplina.nome}
                      {situacao === 'CURSANDO' && ' (cursando)'}
                    </li>
                  ))}
                </ul>
              </>
            )}
            <p className="texto-apoio">
              A troca altera só o fluxo usado no sistema, não o seu vínculo oficial na instituição.
            </p>
            {erroTroca && (
              <p className="alerta erro" role="alert">
                {erroTroca}
              </p>
            )}
          </Dialogo>
        </>
      )}

      <p className="rodape-pagina">Seu caminho, com mais clareza. A simulação não substitui a matrícula oficial.</p>
    </main>
  )
}
