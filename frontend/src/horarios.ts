import type { BlocoHorario, DiaSemana } from './tipos'

// Horário no formato das telas (Figma): "SEG / QUA · 08:00–10:00". Vários intervalos vão
// separados por ";" ("SEG · 08:00–10:00; QUA · 10:00–12:00"). Atividades sem horário fixo
// usam "Carga flexível".

export const DIAS: DiaSemana[] = ['SEG', 'TER', 'QUA', 'QUI', 'SEX', 'SAB', 'DOM']

export const CARGA_FLEXIVEL = 'Carga flexível'

export type HorarioLido =
  | { ok: true; cargaFlexivel: boolean; blocos: BlocoHorario[] }
  | { ok: false; erro: string }

const FORMATO = 'Use o formato SEG / QUA · 08:00–10:00 ou "Carga flexível"'

function semAcento(texto: string) {
  return texto.normalize('NFD').replace(/\p{M}/gu, '').toUpperCase()
}

/** "8h", "08:00", "8:30" → "08:00" / "08:30". */
function hora(h: string, m: string | undefined) {
  const horas = Number(h)
  const minutos = Number(m ?? '0')
  if (horas > 23 || minutos > 59) return null
  return `${String(horas).padStart(2, '0')}:${String(minutos).padStart(2, '0')}`
}

/** Lê o texto do campo de horário. Texto vazio é erro: a oferta precisa de horário ou carga flexível. */
export function lerHorario(texto: string): HorarioLido {
  const limpo = semAcento(texto.trim())
  if (!limpo) return { ok: false, erro: 'Informe o horário ou "Carga flexível"' }
  if (/^CARGA\s+FLEX/.test(limpo) || limpo === 'FLEXIVEL') return { ok: true, cargaFlexivel: true, blocos: [] }

  const blocos: BlocoHorario[] = []
  for (const grupo of limpo.split(';').map((g) => g.trim()).filter(Boolean)) {
    const dias = [...grupo.matchAll(/\b(SEG|TER|QUA|QUI|SEX|SAB|DOM)\b/g)].map((m) => m[1] as DiaSemana)
    const horas = [...grupo.matchAll(/\b(\d{1,2})(?:[:H](\d{2})|H)\b/g)].map((m) => hora(m[1], m[2]))
    if (dias.length === 0) return { ok: false, erro: `Informe o dia (SEG, TER, QUA…). ${FORMATO}` }
    if (horas.length !== 2 || horas.some((h) => h === null)) return { ok: false, erro: FORMATO }
    const [horaInicio, horaFim] = horas as string[]
    if (horaFim <= horaInicio) return { ok: false, erro: 'A hora de fim precisa ser depois da de início' }
    for (const dia of dias) {
      if (blocos.some((b) => b.dia === dia && b.horaInicio === horaInicio)) {
        return { ok: false, erro: `Horário repetido em ${dia}` }
      }
      blocos.push({ dia, horaInicio, horaFim })
    }
  }
  if (blocos.length === 0) return { ok: false, erro: FORMATO }
  return { ok: true, cargaFlexivel: false, blocos: ordenar(blocos) }
}

export function ordenar(blocos: BlocoHorario[]) {
  return [...blocos].sort((a, b) => DIAS.indexOf(a.dia) - DIAS.indexOf(b.dia) || a.horaInicio.localeCompare(b.horaInicio))
}

/** Blocos → texto, juntando os dias com o mesmo intervalo: "SEG / QUA · 08:00–10:00". */
export function formatarHorario(cargaFlexivel: boolean, blocos: BlocoHorario[]) {
  if (cargaFlexivel) return CARGA_FLEXIVEL
  const grupos = new Map<string, DiaSemana[]>()
  for (const b of ordenar(blocos)) {
    const intervalo = `${b.horaInicio}–${b.horaFim}`
    grupos.set(intervalo, [...(grupos.get(intervalo) ?? []), b.dia])
  }
  return [...grupos].map(([intervalo, dias]) => `${dias.join(' / ')} · ${intervalo}`).join('; ')
}
