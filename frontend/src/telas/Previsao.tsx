import { useEffect, useRef, useState } from 'react'
import { api, ErroApi } from '../api'
import { hrefDe } from '../navegacao'
import { ordinalSemestre } from '../rotulos'
import type { PlanejamentoResumo, PrevisaoFormatura, Usuario } from '../tipos'

const MESES = ['jan.', 'fev.', 'mar.', 'abr.', 'maio', 'jun.', 'jul.', 'ago.', 'set.', 'out.', 'nov.', 'dez.']

/** "07 out. 2026", como no protótipo. */
function formatarData(iso: string) {
  const data = new Date(iso)
  return `${String(data.getDate()).padStart(2, '0')} ${MESES[data.getMonth()]} ${data.getFullYear()}`
}

/** "2028.1" → "Primeiro semestre de 2028". */
function semestrePorExtenso(semestre: string) {
  const [ano, periodo] = semestre.split('.')
  return `${periodo === '1' ? 'Primeiro' : 'Segundo'} semestre de ${ano}`
}

/** Planejamento escolhido pelo hash: #/previsao?planejamento=12. Sem ele, vale o principal. */
function lerPlanejamentoId(): number | null {
  const consulta = window.location.hash.split('?')[1]
  const id = Number(new URLSearchParams(consulta).get('planejamento'))
  return Number.isInteger(id) && id > 0 ? id : null
}

/** HU21: previsão de formatura de um planejamento (Figma "Previsão de formatura"). */
export function Previsao({ usuario }: { usuario: Usuario }) {
  const [planejamentos, setPlanejamentos] = useState<PlanejamentoResumo[] | null>(null)
  const [escolhido, setEscolhido] = useState<number | null>(lerPlanejamentoId)
  const [previsao, setPrevisao] = useState<PrevisaoFormatura | null>(null)
  const [curso, setCurso] = useState<string | null>(null)
  const [erro, setErro] = useState<string | null>(null)
  const pendentes = useRef<HTMLElement>(null)

  useEffect(() => {
    Promise.all([api.planejamentos(usuario.id), api.fluxograma(usuario.id)])
      .then(([lista, fluxograma]) => {
        setPlanejamentos(lista)
        setCurso(fluxograma.fluxo.curso.nome)
        // HU21: o principal por padrão. Sem principal, o mais recente (a lista já vem nessa ordem).
        setEscolhido((atual) => atual ?? (lista.find((p) => p.principal) ?? lista[0])?.id ?? null)
      })
      .catch((e) => setErro(e instanceof ErroApi ? e.message : 'Erro ao carregar os planejamentos'))
  }, [usuario.id])

  useEffect(() => {
    if (escolhido == null) return
    setPrevisao(null)
    api
      .previsao(escolhido)
      .then(setPrevisao)
      .catch((e) => setErro(e instanceof ErroApi ? e.message : 'Erro ao carregar a previsão'))
  }, [escolhido])

  if (erro) {
    return (
      <main className="pagina">
        <p className="alerta erro" role="alert">
          {erro}
        </p>
      </main>
    )
  }
  if (!planejamentos) {
    return (
      <main className="pagina">
        <p className="carregando">Carregando…</p>
      </main>
    )
  }

  const cabecalho = (
    <div className="cabecalho-pagina">
      <div>
        {curso && <p className="sobretitulo">{curso}</p>}
        <h1>Previsão de formatura</h1>
      </div>
      {escolhido != null && (
        <a className="botao secundario" href={`${hrefDe('simulacao')}?planejamento=${escolhido}`}>
          Voltar à simulação →
        </a>
      )}
    </div>
  )

  if (planejamentos.length === 0) {
    return (
      <main className="pagina previsao">
        {cabecalho}
        <p className="texto-apoio">
          Você ainda não tem planejamento salvo. <a href={hrefDe('simulacao')}>Monte um na Simulação</a> para ver a
          previsão.
        </p>
      </main>
    )
  }

  const p = previsao
  const t = p?.totais
  const somados = t ? t.creditosConcluidos + t.creditosCursando + t.creditosPlanejados : 0
  const percentual = t && t.totalCreditosExigidos ? Math.floor((100 * somados) / t.totalCreditosExigidos) : 0
  const largura = (n: number) => (t && t.totalCreditosExigidos ? `${(100 * n) / t.totalCreditosExigidos}%` : '0')
  const maiorBarra = Math.max(1, ...(p?.semestres.map((s) => s.quantidadeDisciplinas) ?? [1]))
  const primeiroPlanejado = p?.semestres.findIndex((s) => s.situacao === 'PLANEJADO') ?? -1
  const creditosObrigatoriosPendentes = p?.obrigatoriasPendentes.reduce((soma, d) => soma + d.creditos, 0) ?? 0

  return (
    <main className="pagina previsao">
      {cabecalho}

      <div className="previsao-plano">
        <select
          value={escolhido ?? ''}
          onChange={(e) => setEscolhido(Number(e.target.value))}
          aria-label="Planejamento"
        >
          {escolhido == null && <option value="">Escolha um planejamento</option>}
          {planejamentos.map((pl) => (
            <option key={pl.id} value={pl.id}>
              {pl.nome}
            </option>
          ))}
        </select>
        {p && <small>Atualizado em {formatarData(p.planejamento.atualizadoEm)}</small>}
        {p && (
          <span className={p.completo ? 'selo estado-cursada' : 'selo estado-disponivel'}>
            • {p.completo ? 'Planejamento completo' : 'Estimativa com pendências'}
          </span>
        )}
      </div>

      {escolhido != null && !p && <p className="carregando">Carregando…</p>}

      {p && t && (
        <>
          <div className="previsao-grade">
            <section className="previsao-cartao previsao-conclusao">
              <p className="sobretitulo">Conclusão prevista</p>
              {p.conclusaoPrevista && p.completo ? (
                <>
                  <p className="previsao-ano">{p.conclusaoPrevista}</p>
                  <h2>{semestrePorExtenso(p.conclusaoPrevista)}</h2>
                  <p className="texto-apoio">
                    Esta é uma estimativa, não uma data garantida. A previsão considera a aprovação nas disciplinas
                    planejadas.
                  </p>
                </>
              ) : (
                <>
                  <p className="previsao-ano">—</p>
                  <p className="texto-apoio">
                    {!p.conclusaoPrevista
                      ? 'Nenhuma disciplina planejada.'
                      : t.creditosPendentes > 0
                        ? `Faltam ${t.creditosPendentes} créditos no planejamento. A conclusão aparece quando ele cobrir todos os créditos exigidos.`
                        : 'Faltam disciplinas obrigatórias no planejamento. A conclusão aparece quando ele cobrir todas.'}
                  </p>
                </>
              )}
              <p className="previsao-duracao">
                <span>Duração do percurso</span>
                <span>
                  {p.duracaoSemestres} {p.duracaoSemestres === 1 ? 'semestre' : 'semestres'}
                </span>
              </p>
            </section>

            <section className="previsao-cartao">
              <div className="previsao-titulo">
                <h2>Seu percurso por semestre</h2>
                <span>{p.quantidadeDisciplinas} disciplinas</span>
              </div>
              <p className="previsao-legenda">
                <span className="concluido">Concluídas</span>
                <span className="planejado">Planejadas</span>
              </p>
              <ol className="previsao-barras">
                {p.semestres.map((s, i) => (
                  <li
                    key={s.semestreLetivo}
                    className={
                      s.situacao === 'CONCLUIDO' ? 'concluido' : i === primeiroPlanejado ? 'planejado atual' : 'planejado'
                    }
                  >
                    <span className="previsao-quantidade">{s.quantidadeDisciplinas}</span>
                    <span
                      className="previsao-barra"
                      style={{ height: `${(100 * s.quantidadeDisciplinas) / maiorBarra}%` }}
                      aria-hidden
                    />
                    <strong>{s.semestreLetivo}</strong>
                    <small>{s.creditos} cr</small>
                  </li>
                ))}
              </ol>
              <p className="nota">Número de disciplinas por semestre. Créditos indicados abaixo de cada período.</p>
            </section>
          </div>

          <div className="previsao-grade">
            <section className="previsao-cartao">
              <div className="previsao-titulo">
                <h2>Créditos do planejamento</h2>
                <span>
                  {somados} / {t.totalCreditosExigidos} · {percentual}%
                </span>
              </div>
              <div className="previsao-creditos-barra" aria-hidden>
                <span className="concluido" style={{ width: largura(t.creditosConcluidos) }} />
                <span className="cursando" style={{ width: largura(t.creditosCursando) }} />
                <span className="planejado" style={{ width: largura(t.creditosPlanejados) }} />
                <span className="pendente" style={{ width: largura(t.creditosPendentes) }} />
              </div>
              <dl className="previsao-numeros">
                <div className="concluido">
                  <dt>créditos concluídos</dt>
                  <dd>{t.creditosConcluidos}</dd>
                </div>
                {t.creditosCursando > 0 && (
                  <div className="cursando">
                    <dt>créditos cursando</dt>
                    <dd>{t.creditosCursando}</dd>
                  </div>
                )}
                <div className="planejado">
                  <dt>créditos planejados</dt>
                  <dd>{t.creditosPlanejados}</dd>
                </div>
                <div className="pendente">
                  <dt>créditos pendentes</dt>
                  <dd>{t.creditosPendentes}</dd>
                </div>
              </dl>
            </section>

            {!p.completo && (
              <section className="previsao-aviso">
                <h2>⚠ Seu planejamento está incompleto</h2>
                {t.creditosOptativosFaltantes > 0 && (
                  <p>
                    Faltam {t.creditosOptativosFaltantes} créditos de optativas (catálogo do semestre 99) para atingir
                    os {t.totalCreditosExigidos} exigidos
                  </p>
                )}
                {p.obrigatoriasPendentes.length > 0 && (
                  <p>
                    Faltam {p.obrigatoriasPendentes.length}{' '}
                    {p.obrigatoriasPendentes.length === 1 ? 'disciplina obrigatória' : 'disciplinas obrigatórias'} (
                    {creditosObrigatoriosPendentes} créditos)
                  </p>
                )}
                <button
                  type="button"
                  className="botao-link"
                  onClick={() => pendentes.current?.scrollIntoView({ behavior: 'smooth' })}
                >
                  Revisar disciplinas pendentes →
                </button>
              </section>
            )}
          </div>

          {!p.completo && (
            <section className="previsao-cartao previsao-pendentes" ref={pendentes}>
              <h2>Disciplinas pendentes</h2>
              {p.obrigatoriasPendentes.length > 0 ? (
                <ul>
                  {p.obrigatoriasPendentes.map((d) => (
                    <li key={d.id}>
                      <span className="cartao-codigo">{d.codigo}</span>
                      <span>{d.nome}</span>
                      <small>{d.semestre ? ordinalSemestre(d.semestre) : ''}</small>
                      <small>{d.creditos} cr</small>
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="texto-apoio">Todas as obrigatórias estão cursadas ou planejadas.</p>
              )}
              {t.creditosOptativosFaltantes > 0 && (
                <p className="texto-apoio">
                  Optativas: faltam {t.creditosOptativosFaltantes} de {t.creditosOptativosExigidos} créditos exigidos.
                </p>
              )}
            </section>
          )}
        </>
      )}

      <p className="rodape-pagina">A simulação não substitui a matrícula oficial.</p>
    </main>
  )
}
