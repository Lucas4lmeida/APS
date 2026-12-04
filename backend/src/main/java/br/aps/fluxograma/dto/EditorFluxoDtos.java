package br.aps.fluxograma.dto;

import java.util.List;

import br.aps.fluxograma.model.TipoDisciplina;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Editor de fluxo pela coordenação (HU03, HU20). */
public final class EditorFluxoDtos {

	private EditorFluxoDtos() {
	}

	public record DadosFluxoRequest(
			@NotBlank(message = "Informe o nome do fluxo")
			@Size(max = 20, message = "O nome tem no máximo 20 caracteres") String nome,
			@NotBlank(message = "Informe a vigência")
			@Pattern(regexp = "^[0-9]{4}\\.[12]$", message = "Formato AAAA.S, ex.: 2027.1") String vigenciaInicio,
			@NotNull(message = "Informe os créditos optativos exigidos (pode ser 0)")
			@Min(value = 0, message = "Não pode ser negativo") Integer creditosOptativosExigidos) {
	}

	/** Título opcional do semestre ("Fundamentos", "Bases"...). */
	public record SemestreRequest(@Size(max = 100, message = "O título tem no máximo 100 caracteres") String titulo) {
	}

	/**
	 * Disciplina no editor. Obrigatória tem {@code semestre}; optativa (catálogo) e pré-requisito
	 * externo, não. {@code posicao} é o lugar na linha do semestre ou no catálogo, a partir de 0
	 * (ausente: no fim, ou onde já está). {@code pendente: false} confirma uma externa vinda do CSV.
	 */
	public record DisciplinaRequest(
			@NotBlank(message = "Informe o código")
			@Pattern(regexp = "^[A-Za-z0-9._-]{1,20}$", message = "Até 20 letras, números, ponto, hífen ou sublinhado")
			@Schema(example = "CC141") String codigo,
			@NotBlank(message = "Informe o nome") @Size(max = 255, message = "No máximo 255 caracteres") String nome,
			@NotNull(message = "Informe os créditos") @Min(value = 0, message = "Não pode ser negativo")
			@Max(value = 99, message = "No máximo 99") Integer creditos,
			@NotNull(message = "Informe a carga horária") @Min(value = 0, message = "Não pode ser negativa")
			@Max(value = 9999, message = "No máximo 9999") Integer cargaHoraria,
			@NotNull(message = "Informe o tipo") TipoDisciplina tipo,
			Integer semestre,
			@Min(value = 0, message = "A posição começa em 0") Integer posicao,
			@Schema(description = "Ids de disciplinas do mesmo fluxo") List<Long> preRequisitos,
			@Schema(description = "Só pré-requisito externo: false confirma; true volta a pendente (descartar)")
			Boolean pendente) {
	}
}
