package br.aps.fluxograma.dto;

import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import br.aps.fluxograma.model.DiaSemana;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Horários indisponíveis do aluno (HU17). Horas no formato HH:mm. */
public final class HorarioDtos {

	private HorarioDtos() {
	}

	/** Usado para cadastrar e para editar (PUT substitui os três campos). */
	public record HorarioRequest(@Schema(example = "TER") @NotNull(message = "Informe o dia da semana") DiaSemana dia,
			@Schema(type = "string", example = "18:00") @JsonFormat(pattern = "HH:mm")
			@NotNull(message = "Informe a hora de início") LocalTime horaInicio,
			@Schema(type = "string", example = "22:00") @JsonFormat(pattern = "HH:mm")
			@NotNull(message = "Informe a hora de fim") LocalTime horaFim) {
	}

	public record HorarioResposta(Long id, DiaSemana dia,
			@Schema(type = "string", example = "18:00") @JsonFormat(pattern = "HH:mm") LocalTime horaInicio,
			@Schema(type = "string", example = "22:00") @JsonFormat(pattern = "HH:mm") LocalTime horaFim) {
	}
}
