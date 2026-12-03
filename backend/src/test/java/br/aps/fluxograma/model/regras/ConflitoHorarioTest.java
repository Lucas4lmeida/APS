package br.aps.fluxograma.model.regras;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import br.aps.fluxograma.model.DiaSemana;
import br.aps.fluxograma.model.regras.ConflitoHorario.Bloco;

class ConflitoHorarioTest {

	private static Bloco bloco(DiaSemana dia, String inicio, String fim) {
		return new Bloco(dia, LocalTime.parse(inicio), LocalTime.parse(fim));
	}

	@Test
	@DisplayName("Conflita quando há interseção no mesmo dia, nos dois sentidos")
	void intersecao() {
		Bloco a = bloco(DiaSemana.TER, "14:00", "16:00");
		Bloco b = bloco(DiaSemana.TER, "15:00", "17:00");
		assertThat(ConflitoHorario.conflitam(a, b)).isTrue();
		assertThat(ConflitoHorario.conflitam(b, a)).isTrue();
		assertThat(ConflitoHorario.conflitam(a, bloco(DiaSemana.TER, "14:30", "15:00"))).isTrue();
	}

	@Test
	@DisplayName("Não conflita em dias diferentes nem quando um termina quando o outro começa")
	void semConflito() {
		Bloco a = bloco(DiaSemana.TER, "14:00", "16:00");
		assertThat(ConflitoHorario.conflitam(a, bloco(DiaSemana.QUI, "14:00", "16:00"))).isFalse();
		assertThat(ConflitoHorario.conflitam(a, bloco(DiaSemana.TER, "16:00", "18:00"))).isFalse();
		assertThat(ConflitoHorario.conflitam(a, bloco(DiaSemana.TER, "10:00", "14:00"))).isFalse();
	}
}
