package br.aps.fluxograma.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;

import br.aps.fluxograma.model.DiaSemana;
import br.aps.fluxograma.model.TipoDisciplina;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** Oferta de disciplinas do período de matrícula (HU05). Horas no formato HH:mm. */
public final class OfertaDtos {

	private OfertaDtos() {
	}

	public record BlocoDto(@Schema(example = "SEG") DiaSemana dia,
			@Schema(type = "string", example = "08:00") @JsonFormat(pattern = "HH:mm") LocalTime horaInicio,
			@Schema(type = "string", example = "10:00") @JsonFormat(pattern = "HH:mm") LocalTime horaFim) {
	}

	/** Uma disciplina ofertada. Com {@code cargaFlexivel}, {@code blocos} fica vazio. */
	public record OfertaRequest(@NotNull(message = "Informe a disciplina") Long disciplinaId, String professor,
			boolean cargaFlexivel, List<BlocoDto> blocos) {
	}

	/** Conjunto completo de ofertas do fluxo no período: o que não vier deixa de ser ofertado. */
	public record OfertasRequest(@NotNull(message = "Envie a lista de ofertas (pode ser vazia)")
			List<@Valid OfertaRequest> ofertas) {
	}

	/**
	 * Para o aluno, fora do período aberto, {@code professor}, {@code cargaFlexivel} e
	 * {@code blocos} vêm nulos (HU14).
	 */
	public record OfertaResposta(Long disciplinaId, String codigo, String nome, int creditos, TipoDisciplina tipo,
			Integer semestre, String professor, Boolean cargaFlexivel, List<BlocoDto> blocos) {

		public OfertaResposta semHorarioNemProfessor() {
			return new OfertaResposta(disciplinaId, codigo, nome, creditos, tipo, semestre, null, null, null);
		}
	}

	public record PeriodoResumo(Long id, String semestreLetivo, LocalDate dataInicio, LocalDate dataFim,
			boolean aberto) {
	}

	/** Ofertas do período para um fluxo, na ordem do fluxo (semestre e posição; optativas no fim). */
	public record OfertasResposta(PeriodoResumo periodo, Long fluxoId, String fluxoNome,
			List<OfertaResposta> ofertas) {
	}
}
