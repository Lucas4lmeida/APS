package br.aps.fluxograma.model.regras;

import java.time.LocalTime;

import br.aps.fluxograma.model.DiaSemana;

/**
 * Conflito de horário (arquitetura, seção 5; HU16 e HU17): dois blocos no mesmo dia com
 * inicio1 < fim2 e inicio2 < fim1. Um bloco que termina quando o outro começa não conflita.
 * Carga flexível não tem bloco, então não entra aqui.
 */
public final class ConflitoHorario {

	private ConflitoHorario() {
	}

	public record Bloco(DiaSemana dia, LocalTime inicio, LocalTime fim) {
	}

	public static boolean conflitam(Bloco a, Bloco b) {
		return a.dia() == b.dia() && a.inicio().isBefore(b.fim()) && b.inicio().isBefore(a.fim());
	}
}
