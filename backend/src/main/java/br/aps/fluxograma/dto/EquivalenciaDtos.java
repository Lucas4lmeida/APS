package br.aps.fluxograma.dto;

import java.util.List;

import br.aps.fluxograma.model.TipoDisciplina;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Equivalências entre disciplinas de fluxos diferentes (HU04). */
public final class EquivalenciaDtos {

	private EquivalenciaDtos() {
	}

	/** Uma ponta do par, com o fluxo a que pertence. {@code semestre} é nulo nas optativas. */
	public record DisciplinaEquivalencia(Long id, String codigo, String nome, int creditos, int cargaHoraria,
			TipoDisciplina tipo, Integer semestre, Long fluxoId, String fluxoNome) {
	}

	/**
	 * Par de disciplinas equivalentes. A relação é simétrica; a resposta põe em {@code disciplina}
	 * a ponta do fluxo (ou da disciplina) consultado e em {@code equivalente} a outra.
	 */
	public record EquivalenciaResposta(DisciplinaEquivalencia disciplina, DisciplinaEquivalencia equivalente) {
	}

	public record PaginaEquivalencias(List<EquivalenciaResposta> itens, int total, int pagina, int tamanho,
			int totalPaginas) {
	}

	public record NovaEquivalenciaRequest(
			@NotNull(message = "Escolha a disciplina equivalente")
			@Schema(description = "Disciplina de outro fluxo do mesmo curso") Long equivalenteId) {
	}

	/** Troca o par por outro (editar = remover + cadastrar, numa transação só). */
	public record AlterarEquivalenciaRequest(
			@NotNull(message = "Escolha a disciplina do Fluxo A") Long disciplinaId,
			@NotNull(message = "Escolha a disciplina do Fluxo B") Long equivalenteId) {
	}
}
