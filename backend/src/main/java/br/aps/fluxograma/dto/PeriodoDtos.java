package br.aps.fluxograma.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Períodos de matrícula (HU02). */
public final class PeriodoDtos {

	private PeriodoDtos() {
	}

	/** Usado para criar e para corrigir (PUT substitui os três campos). */
	public record PeriodoRequest(
			@NotBlank(message = "Informe o semestre letivo")
			@Pattern(regexp = "\\d{4}\\.[12]", message = "Semestre letivo no formato 2026.2") String semestreLetivo,
			@NotNull(message = "Informe a data de início") LocalDate dataInicio,
			@NotNull(message = "Informe a data de fim") LocalDate dataFim) {
	}

	public record PeriodoResposta(Long id, Long cursoId, String semestreLetivo, LocalDate dataInicio,
			LocalDate dataFim, boolean aberto) {
	}
}
