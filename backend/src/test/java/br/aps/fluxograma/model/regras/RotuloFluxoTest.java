package br.aps.fluxograma.model.regras;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import br.aps.fluxograma.model.StatusFluxo;
import br.aps.fluxograma.model.regras.RotuloFluxo.Entrada;

class RotuloFluxoTest {

	@Test
	@DisplayName("Atual é o publicado de vigência mais recente, mesmo futura; os outros publicados ficam Em acompanhamento")
	void rotulos() {
		List<Entrada> fluxos = List.of(
				new Entrada(1, StatusFluxo.PUBLICADO, SemestreLetivo.parse("2015.1")),
				new Entrada(2, StatusFluxo.PUBLICADO, SemestreLetivo.parse("2023.1")),
				new Entrada(3, StatusFluxo.PUBLICADO, SemestreLetivo.parse("2099.1")),
				new Entrada(4, StatusFluxo.RASCUNHO, SemestreLetivo.parse("2100.1")));

		Map<Long, RotuloFluxo> rotulos = RotuloFluxo.calcular(fluxos);

		assertThat(rotulos).containsEntry(1L, RotuloFluxo.EM_ACOMPANHAMENTO)
			.containsEntry(2L, RotuloFluxo.EM_ACOMPANHAMENTO)
			.containsEntry(3L, RotuloFluxo.ATUAL)
			.containsEntry(4L, RotuloFluxo.RASCUNHO);
	}

	@Test
	@DisplayName("Sem nenhum publicado, só há rascunhos")
	void soRascunhos() {
		List<Entrada> fluxos = List.of(new Entrada(1, StatusFluxo.RASCUNHO, SemestreLetivo.parse("2023.1")));

		assertThat(RotuloFluxo.calcular(fluxos)).containsExactlyEntriesOf(Map.of(1L, RotuloFluxo.RASCUNHO));
	}

	@Test
	@DisplayName("Semestre letivo: formato AAAA.S e semestre da data")
	void semestreLetivo() {
		assertThat(SemestreLetivo.daData(LocalDate.of(2026, 11, 25))).hasToString("2026.2");
		assertThat(SemestreLetivo.daData(LocalDate.of(2026, 6, 30))).hasToString("2026.1");
		assertThat(SemestreLetivo.parse("2023.1")).isLessThan(SemestreLetivo.parse("2023.2"));
		assertThat(SemestreLetivo.parse("2023.2")).isLessThan(SemestreLetivo.parse("2024.1"));
		assertThatThrownBy(() -> SemestreLetivo.parse("2023.3")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> SemestreLetivo.parse("23.1")).isInstanceOf(IllegalArgumentException.class);
	}
}
