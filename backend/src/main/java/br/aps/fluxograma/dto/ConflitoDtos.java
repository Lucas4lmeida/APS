package br.aps.fluxograma.dto;

import java.time.LocalTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;

import br.aps.fluxograma.model.DiaSemana;
import io.swagger.v3.oas.annotations.media.Schema;

/** Conflitos de horário na seleção do período de matrícula (HU16, HU17). */
public final class ConflitoDtos {

	private ConflitoDtos() {
	}

	public enum TipoConflito {
		/** Duas disciplinas selecionadas com aula no mesmo dia e horário (HU16). */
		ENTRE_DISCIPLINAS,
		/** Disciplina selecionada com aula num horário indisponível do aluno (HU17). */
		HORARIO_INDISPONIVEL
	}

	public record DisciplinaConflito(Long id, String codigo, String nome) {
	}

	/**
	 * Um conflito num dia. {@code horaInicio} e {@code horaFim} são o trecho em que os horários
	 * se sobrepõem. {@code horarioIndisponivelId} só vem no tipo HORARIO_INDISPONIVEL.
	 */
	public record Conflito(TipoConflito tipo, List<DisciplinaConflito> disciplinas, Long horarioIndisponivelId,
			DiaSemana dia, @Schema(type = "string", example = "15:00") @JsonFormat(pattern = "HH:mm") LocalTime horaInicio,
			@Schema(type = "string", example = "16:00") @JsonFormat(pattern = "HH:mm") LocalTime horaFim,
			String mensagem) {
	}

	/**
	 * Conflitos do semestre do planejamento que cai no período. {@code semestreSimulado} é nulo
	 * quando o planejamento não chega a esse semestre. Fora do período aberto a lista vem vazia,
	 * porque o aluno não vê os horários das ofertas (HU14).
	 */
	public record ConflitosResposta(Long planejamentoId, Long periodoId, String semestreLetivo,
			boolean periodoAberto, Integer semestreSimulado, List<Conflito> conflitos) {
	}
}
