package br.aps.fluxograma.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Criação de fluxo pela coordenação: do zero, duplicando ou por CSV (HU03). */
public final class CriacaoFluxoDtos {

	private CriacaoFluxoDtos() {
	}

	public static final int MAX_SEMESTRES = 30;

	/**
	 * Novo fluxo do zero ou duplicando {@code baseFluxoId}. Ao duplicar, os semestres vêm do
	 * fluxo base e {@code quantidadeSemestres} só acrescenta semestres vazios no fim.
	 */
	public record NovoFluxoRequest(
			@NotBlank(message = "Informe o nome do fluxo")
			@Size(max = 20, message = "O nome tem no máximo 20 caracteres")
			@Schema(example = "2027.1") String nome,
			@NotBlank(message = "Informe a vigência")
			@Pattern(regexp = "^[0-9]{4}\\.[12]$", message = "Formato AAAA.S, ex.: 2027.1")
			@Schema(example = "2027.1") String vigenciaInicio,
			@NotNull(message = "Informe a quantidade inicial de semestres")
			@Min(value = 1, message = "Pelo menos 1 semestre")
			@Max(value = MAX_SEMESTRES, message = "No máximo " + MAX_SEMESTRES + " semestres")
			Integer quantidadeSemestres,
			@NotNull(message = "Informe os créditos optativos exigidos (pode ser 0)")
			@Min(value = 0, message = "Não pode ser negativo")
			Integer creditosOptativosExigidos,
			@Schema(description = "Fluxo do mesmo curso a duplicar; ausente para começar do zero")
			Long baseFluxoId) {
	}
}
