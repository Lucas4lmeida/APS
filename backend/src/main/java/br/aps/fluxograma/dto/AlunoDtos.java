package br.aps.fluxograma.dto;

import br.aps.fluxograma.dto.FluxoDtos.FluxoDetalhe;
import br.aps.fluxograma.model.Situacao;
import br.aps.fluxograma.model.regras.ResumoProgresso;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Área do aluno (HU06, HU07, HU08, HU18, HU19). */
public final class AlunoDtos {

	private AlunoDtos() {
	}

	public record AlunoResumo(Long id, String nome, String matricula, Long fluxoId) {
	}

	/**
	 * {@code confirmarTroca: true} confirma a troca de fluxo (HU13) mesmo com disciplinas marcadas
	 * no fluxo atual; sem ele, só a seleção do fluxo inicial (HU06).
	 */
	public record SelecionarFluxoRequest(@NotNull(message = "Informe o fluxo") Long fluxoId,
			@Schema(description = "true para confirmar a troca de fluxo (HU13)") Boolean confirmarTroca) {

		public boolean ehTroca() {
			return Boolean.TRUE.equals(confirmarTroca);
		}
	}

	public record MarcacaoRequest(
			@Schema(description = "CURSADA ou CURSANDO", example = "CURSANDO")
			@NotNull(message = "Informe a situação: CURSADA ou CURSANDO") Situacao situacao) {
	}

	public record MarcacaoResposta(Long disciplinaId, String codigo, Situacao situacao) {
	}

	/** Fluxo do aluno com o estado de cada disciplina e o resumo do progresso. */
	public record FluxogramaResposta(AlunoResumo aluno, FluxoDetalhe fluxo, ResumoProgresso resumo) {
	}
}
