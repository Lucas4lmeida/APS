import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { api, ErroApi } from '../api'
import { Dialogo } from '../componentes/Dialogo'
import { Icone } from '../componentes/Icone'
import { DIAS } from '../horarios'
import { hrefDe } from '../navegacao'
import type { ConflitosPlanejamento, DiaSemana, HorarioIndisponivel, Usuario } from '../tipos'

// HU17 (Figma "Horários indisponíveis"). Cada cartão junta os dias com o mesmo intervalo,
// como "SEG / QUA · 14:00–18:00"; no back cada dia é um registro.

const SIGLA: Record<DiaSemana, string> = {
  SEG: 'SEG',
  TER: 'TER',
  QUA: 'QUA',
  QUI: 'QUI',
  SEX: 'SEX',
  SAB: 'SÁB',
  DOM: 'DOM',
}

const NOME: Record<DiaSemana, string> = {
  SEG: 'segunda',
  TER: 'terça',
  QUA: 'quarta',
  QUI: 'quinta',
  SEX: 'sexta',
  SAB: 'sábado',
  DOM: 'domingo',
}

interface Grupo {
  chave: string
  horaInicio: string
  horaFim: string
  blocos: HorarioIndisponivel[]
}

type Ordem = 'dia' | 'inicio'

function mensagem(e: unknown, padrao: string) {
  if (e instanceof ErroApi) {
    return e.detalhes.length > 0 ? `${e.message}: ${e.detalhes.map((d) => d.mensagem).join('; ')}` : e.message
  }
  return padrao
}

function minutos(hora: string) {
  const [h, m] = hora.split(':').map(Number)
  return h * 60 + m
}

function agrupar(horarios: HorarioIndisponivel[], ordem: Ordem): Grupo[] {
  const grupos = new Map<string, Grupo>()
  for (const h of horarios) {
    const chave = `${h.horaInicio}-${h.horaFim}`
    const grupo = grupos.get(chave) ?? { chave, horaInicio: h.horaInicio, horaFim: h.horaFim, blocos: [] }
    grupo.blocos.push(h)
    grupos.set(chave, grupo)
  }
  const lista = [...grupos.values()]
  for (const g of lista) g.blocos.sort((a, b) => DIAS.indexOf(a.dia) - DIAS.indexOf(b.dia))
  const primeiroDia = (g: Grupo) => DIAS.indexOf(g.blocos[0].dia)
  return lista.sort((a, b) =>
    ordem === 'dia'
      ? primeiroDia(a) - primeiroDia(b) || a.horaInicio.localeCompare(b.horaInicio)
      : a.horaInicio.localeCompare(b.horaInicio) || primeiroDia(a) - primeiroDia(b),
  )
}

function titulo(g: Grupo) {
  return `${g.blocos.map((b) => SIGLA[b.dia]).join(' / ')} · ${g.horaInicio}–${g.horaFim}`
}

/** "Segunda e quarta, das 14:00 às 18:00". */
function descricao(g: Grupo) {
  const nomes = g.blocos.map((b) => NOME[b.dia])
  const dias = nomes.length > 1 ? `${nomes.slice(0, -1).join(', ')} e ${nomes[nomes.length - 1]}` : nomes[0]
  return `${dias[0].toUpperCase()}${dias.slice(1)}, das ${g.horaInicio} às ${g.horaFim}`
}

/** "8 h por semana", "1 h 30 min por semana". */
function cargaSemanal(g: Grupo) {
  const total = (minutos(g.horaFim) - minutos(g.horaInicio)) * g.blocos.length
  const h = Math.floor(total / 60)
  const m = total % 60
  return `${[h > 0 && `${h} h`, m > 0 && `${m} min`].filter(Boolean).join(' ')} por semana`
}

export function HorariosIndisponiveis({ usuario }: { usuario: Usuario }) {
  const [curso, setCurso] = useState<string | null>(null)
  const [horarios, setHorarios] = useState<HorarioIndisponivel[] | null>(null)
  const [conflitos, setConflitos] = useState<ConflitosPlanejamento | null>(null)
  const [ordem, setOrdem] = useState<Ordem>('dia')
  const [editando, setEditando] = useState<Grupo | 'novo' | null>(null)
  const [erro, setErro] = useState<string | null>(null)
  const [sucesso, setSucesso] = useState<string | null>(null)

  const carregar = useCallback(async () => {
    const [fluxograma, lista, planejamentos] = await Promise.all([
      api.fluxograma(usuario.id),
      api.horariosIndisponiveis(usuario.id),
      api.planejamentos(usuario.id),
    ])
    setCurso(fluxograma.fluxo.curso.nome)
    setHorarios(lista)
    // O aviso no cartão vale para o planejamento que a Matrícula abre por padrão (o principal),
    // e só enquanto há período aberto.
    const periodos = await api.periodos(fluxograma.fluxo.curso.id)
    const aberto = periodos.find((p) => p.aberto)
    const plano = planejamentos.find((p) => p.principal) ?? planejamentos[0]
    setConflitos(aberto && plano ? await api.conflitos(plano.id, aberto.id) : null)
  }, [usuario.id])

  useEffect(() => {
    carregar().catch((e) => setErro(mensagem(e, 'Erro ao carregar os horários indisponíveis')))
  }, [carregar])

  async function aposAlterar(texto: string) {
    setEditando(null)
    setSucesso(texto)
    setErro(null)
    await carregar().catch((e) => setErro(mensagem(e, 'Erro ao recarregar os horários')))
  }

  // Com vários dias, parte das chamadas pode ter passado: recarrega para mostrar o que ficou salvo.
  async function aposFalhar(texto: string) {
    setEditando(null)
    setSucesso(null)
    setErro(texto)
    await carregar().catch(() => undefined)
  }

  if (!horarios) {
    return (
      <main className="pagina horarios">
        {erro ? (
          <p className="alerta erro" role="alert">
            {erro}
          </p>
        ) : (
          <p className="carregando">Carregando…</p>
        )}
      </main>
    )
  }

  const grupos = agrupar(horarios, ordem)
  const emPeriodo = conflitos && conflitos.semestreSimulado != null ? conflitos : null

  return (
    <main className="pagina horarios">
      <div className="cabecalho-pagina">
        <div>
          <p className="sobretitulo">{curso}</p>
          <h1>Horários indisponíveis</h1>
          <p className="texto-apoio">
            Informe quando você não pode ter aula. Na matrícula do período, ofertas nesses horários aparecem com aviso
            de conflito.
          </p>
        </div>
        <button
          type="button"
          className="botao primario"
          onClick={() => {
            setEditando('novo')
            setSucesso(null)
          }}
        >
          + Novo horário
        </button>
      </div>

      {erro && (
        <p className="alerta erro" role="alert">
          {erro}
        </p>
      )}
      {sucesso && (
        <p className="alerta sucesso" role="status">
          {sucesso}
        </p>
      )}

      {grupos.length > 0 && (
        <div className="barra-lista">
          <span>{`${grupos.length} ${grupos.length === 1 ? 'horário cadastrado' : 'horários cadastrados'}`}</span>
          {grupos.length > 1 && (
            <label className="ordenar">
              Ordenar por
              <select value={ordem} onChange={(e) => setOrdem(e.target.value as Ordem)}>
                <option value="dia">Dia da semana</option>
                <option value="inicio">Hora de início</option>
              </select>
            </label>
          )}
        </div>
      )}

      {grupos.length === 0 ? (
        <section className="horarios-vazio">
          <h2>Nenhum horário cadastrado.</h2>
          <p className="texto-apoio">
            Cadastre os blocos da sua rotina em que não dá para ter aula, como trabalho ou estágio. Você pode editar ou
            remover depois.
          </p>
        </section>
      ) : (
        <ul className="lista-horarios">
          {grupos.map((g) => {
            const ids = new Set(g.blocos.map((b) => b.id))
            const codigos = [
              ...new Set(
                (emPeriodo?.conflitos ?? [])
                  .filter((c) => c.tipo === 'HORARIO_INDISPONIVEL' && ids.has(c.horarioIndisponivelId ?? -1))
                  .flatMap((c) => c.disciplinas.map((d) => d.codigo)),
              ),
            ]
            return (
              <li key={g.chave} className="cartao-horario">
                <span className="icone-horario" aria-hidden>
                  <Icone nome="calendario" tamanho={20} />
                </span>
                <div className="horario-identificacao">
                  <h2>{titulo(g)}</h2>
                  <p>{descricao(g)}</p>
                </div>
                <div className="horario-carga">
                  <p>
                    <span className="numeros">{cargaSemanal(g)}</span>
                    <small>{g.blocos.length === 1 ? '1 dia' : `${g.blocos.length} dias`}</small>
                  </p>
                  {emPeriodo &&
                    (codigos.length > 0 ? (
                      <span className="selo horario-conflito">
                        • Conflita com {codigos.join(', ')} em {emPeriodo.semestreLetivo}
                      </span>
                    ) : (
                      <span className="selo horario-livre">• Sem conflitos em {emPeriodo.semestreLetivo}</span>
                    ))}
                </div>
                <button
                  type="button"
                  className="botao secundario"
                  aria-label={`Editar ${titulo(g)}`}
                  onClick={() => {
                    setEditando(g)
                    setSucesso(null)
                  }}
                >
                  Editar
                </button>
              </li>
            )
          })}
        </ul>
      )}

      <aside className="horarios-dica">
        <Icone nome="info" />
        <div>
          <strong>Os conflitos aparecem na matrícula do período.</strong>
          <p>
            Ofertas nesses horários recebem o mesmo aviso do choque entre disciplinas.{' '}
            <a href={hrefDe('matricula')}>Ir para a Matrícula do período</a>
          </p>
        </div>
      </aside>

      {editando && (
        <FormularioHorario
          alunoId={usuario.id}
          grupo={editando === 'novo' ? null : editando}
          todos={horarios}
          aoFechar={() => setEditando(null)}
          aoSalvar={aposAlterar}
          aoFalhar={aposFalhar}
        />
      )}
    </main>
  )
}

/** Cadastro e edição de um cartão: dias marcados + intervalo. Desmarcar um dia remove só aquele dia. */
function FormularioHorario({
  alunoId,
  grupo,
  todos,
  aoFechar,
  aoSalvar,
  aoFalhar,
}: {
  alunoId: number
  grupo: Grupo | null
  todos: HorarioIndisponivel[]
  aoFechar: () => void
  aoSalvar: (mensagem: string) => Promise<void>
  aoFalhar: (mensagem: string) => Promise<void>
}) {
  const [dias, setDias] = useState<Set<DiaSemana>>(() => new Set(grupo?.blocos.map((b) => b.dia) ?? []))
  const [inicio, setInicio] = useState(grupo?.horaInicio ?? '')
  const [fim, setFim] = useState(grupo?.horaFim ?? '')
  const [removendo, setRemovendo] = useState(false)
  const [enviando, setEnviando] = useState(false)

  const proprios = new Set(grupo?.blocos.map((b) => b.id) ?? [])
  const repetidos = DIAS.filter(
    (d) => dias.has(d) && todos.some((h) => !proprios.has(h.id) && h.dia === d && h.horaInicio === inicio),
  )
  const problema =
    dias.size === 0
      ? 'Marque pelo menos um dia.'
      : !inicio || !fim
        ? 'Informe a hora de início e a de fim.'
        : fim <= inicio
          ? 'A hora de fim precisa ser depois da hora de início.'
          : repetidos.length > 0
            ? `Já existe horário em ${repetidos.map((d) => SIGLA[d]).join(', ')} começando às ${inicio}.`
            : null

  function alternar(dia: DiaSemana) {
    setDias((atual) => {
      const novo = new Set(atual)
      if (novo.has(dia)) novo.delete(dia)
      else novo.add(dia)
      return novo
    })
  }

  async function salvar(e: FormEvent) {
    e.preventDefault()
    if (problema) return
    setEnviando(true)
    const dados = (dia: DiaSemana) => ({ dia, horaInicio: inicio, horaFim: fim })
    try {
      const existentes = grupo?.blocos ?? []
      // Primeiro o que sai, para não esbarrar na regra de um horário por dia e hora de início.
      for (const b of existentes.filter((b) => !dias.has(b.dia))) await api.removerHorario(b.id)
      for (const b of existentes.filter((b) => dias.has(b.dia))) {
        if (b.horaInicio !== inicio || b.horaFim !== fim) await api.atualizarHorario(b.id, dados(b.dia))
      }
      const novos = DIAS.filter((d) => dias.has(d) && !existentes.some((b) => b.dia === d))
      for (const dia of novos) await api.cadastrarHorario(alunoId, dados(dia))
      await aoSalvar(grupo ? 'Horário atualizado.' : 'Horário cadastrado.')
    } catch (e) {
      await aoFalhar(mensagem(e, 'Erro ao salvar o horário'))
    }
  }

  async function remover() {
    if (!grupo) return
    setEnviando(true)
    try {
      for (const b of grupo.blocos) await api.removerHorario(b.id)
      await aoSalvar(`${titulo(grupo)} removido.`)
    } catch (e) {
      await aoFalhar(mensagem(e, 'Erro ao remover o horário'))
    }
  }

  if (removendo && grupo) {
    return (
      <Dialogo
        titulo="Remover horário?"
        aberto
        aoFechar={aoFechar}
        acoes={
          <>
            <button type="button" className="botao discreto" onClick={() => setRemovendo(false)} disabled={enviando}>
              Voltar
            </button>
            <button type="button" className="botao perigo" onClick={remover} disabled={enviando}>
              {enviando ? 'Removendo…' : 'Remover'}
            </button>
          </>
        }
      >
        <p className="texto-apoio">
          {titulo(grupo)} deixa de contar na matrícula do período: ofertas nesse horário não terão mais o aviso de
          conflito.
        </p>
      </Dialogo>
    )
  }

  return (
    <Dialogo
      titulo={grupo ? 'Editar horário' : 'Novo horário'}
      aberto
      aoFechar={aoFechar}
      acoes={
        <>
          {grupo && (
            <button
              type="button"
              className="botao perigo-contorno horario-remover"
              onClick={() => setRemovendo(true)}
              disabled={enviando}
            >
              Remover
            </button>
          )}
          <button type="button" className="botao discreto" onClick={aoFechar} disabled={enviando}>
            Cancelar
          </button>
          <button type="submit" form="formulario-horario" className="botao primario" disabled={enviando || !!problema}>
            {enviando ? 'Salvando…' : 'Salvar'}
          </button>
        </>
      }
    >
      <form id="formulario-horario" className="formulario horario-formulario" onSubmit={salvar}>
        <fieldset className="horario-dias">
          <legend>Dias</legend>
          {DIAS.map((d) => (
            <label key={d} className={dias.has(d) ? 'dia marcado' : 'dia'}>
              <input type="checkbox" checked={dias.has(d)} onChange={() => alternar(d)} />
              {SIGLA[d]}
            </label>
          ))}
        </fieldset>
        <div className="linha-campos">
          <label className="campo">
            <span>Início</span>
            <input type="time" value={inicio} onChange={(e) => setInicio(e.target.value)} required />
          </label>
          <label className="campo">
            <span>Fim</span>
            <input type="time" value={fim} onChange={(e) => setFim(e.target.value)} required />
          </label>
        </div>
        {problema && (dias.size > 0 || inicio || fim) && <small className="horario-problema">{problema}</small>}
      </form>
    </Dialogo>
  )
}
