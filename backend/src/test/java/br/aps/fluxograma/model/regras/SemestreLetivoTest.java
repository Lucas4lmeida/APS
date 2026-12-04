package br.aps.fluxograma.model.regras;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SemestreLetivoTest {

	@Test
	@DisplayName("Próximo semestre a começar: .1 em março, .2 em agosto")
	void proximoAComecar() {
		assertThat(SemestreLetivo.proximoAComecar(LocalDate.of(2027, 1, 15))).hasToString("2027.1");
		assertThat(SemestreLetivo.proximoAComecar(LocalDate.of(2027, 2, 28))).hasToString("2027.1");
		assertThat(SemestreLetivo.proximoAComecar(LocalDate.of(2027, 3, 1))).hasToString("2027.2");
		assertThat(SemestreLetivo.proximoAComecar(LocalDate.of(2027, 7, 31))).hasToString("2027.2");
		assertThat(SemestreLetivo.proximoAComecar(LocalDate.of(2026, 8, 1))).hasToString("2027.1");
		assertThat(SemestreLetivo.proximoAComecar(LocalDate.of(2026, 12, 4))).hasToString("2027.1");
	}

	@Test
	@DisplayName("Somar semestres atravessa o ano")
	void somar() {
		assertThat(SemestreLetivo.parse("2026.2").somar(1)).hasToString("2027.1");
		assertThat(SemestreLetivo.parse("2027.1").somar(3)).hasToString("2028.2");
	}
}
