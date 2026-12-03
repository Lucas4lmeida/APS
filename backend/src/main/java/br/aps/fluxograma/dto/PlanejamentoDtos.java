package br.aps.fluxograma.dto;

import java.time.Instant;
import java.util.List;

import br.aps.fluxograma.dto.FluxoDtos.FluxoDetalhe;
import br.aps.fluxograma.model.TipoDisciplina;
import br.aps.fluxograma.model.regras.SimulacaoPlanejamento.Motivo;
import br.aps.fluxograma.model.regras.SimulacaoPlanejamento.Totais;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Planejamentos e simulação semestre a semestre (HU10, HU11, HU15). */
public final class PlanejamentoDtos {

	private PlanejamentoDtos() {
	}

	/** Disciplinas de um semestre simulado; a posição na lista {@code semestres} é o número do semestre. */
	public record SemestreRequest(@NotNull(message = "Informe as disciplinas do semestre (pode ser vazia)")
	List<@NotNull Long> disciplinas) {
	}

	public record CriarPlanejamentoRequest(
			@NotBlank(message = "Informe o nome do planejamento")
			@Size(max = 100, message = "O nome tem no máximo 100 caracteres") String nome,
			@Schema(description = "Marcar como principal (o anterior deixa de ser)")
			Boolean principal,
			@NotNull(message = "Informe os semestres simulados")
			@Size(max = 30, message = "No máximo 30 semestres simulados")
			List<@Valid @NotNull SemestreRequest> semestres,
			@Schema(description = "Fluxo simulado (HU12); sem ele, o fluxo atual do aluno")
			Long fluxoId) {
	}

	/** Alteração parcial: campos ausentes (null) ficam como estão. */
	public record AtualizarPlanejamentoRequest(
			@Size(max = 100, message = "O nome tem no máximo 100 caracteres") String nome,
			@Schema(description = "true marca como principal (o anterior deixa de ser); false só desmarca")
			Boolean principal,
			@Size(max = 30, message = "No máximo 30 semestres simulados")
			List<@Valid @NotNull SemestreRequest> semestres,
			@Schema(description = "true para \"Confirmar seleção\" (HU16): só é aceito com o período aberto e sem conflito de horário")
			Boolean confirmarSelecao,
			@Schema(description = "Período de matrícula da seleção; obrigatório para confirmar")
			Long periodoId) {

		public boolean ehConfirmacao() {
			return Boolean.TRUE.equals(confirmarSelecao);
		}
	}

	/**
	 * Item da lista de planejamentos (HU11): conclusão prevista, créditos em relação ao total
	 * exigido e datas. {@code conclusaoPrevista} é nulo quando não há disciplina planejada.
	 */
	public record PlanejamentoResumo(Long id, String nome, boolean principal, Long fluxoId, String fluxoNome,
			String semestreInicial, String conclusaoPrevista, int quantidadeSemestres, int quantidadeDisciplinas,
			Totais totais, boolean valido, Instant criadoEm, Instant atualizadoEm) {
	}

	public record DisciplinaPlanejada(Long id, String codigo, String nome, int creditos, TipoDisciplina tipo,
			Integer semestre) {
	}

	public record SemestrePlanejado(int numero, String semestreLetivo, List<DisciplinaPlanejada> disciplinas,
			int creditos, int creditosOptativos) {
	}

	/**
	 * Seleção salva que deixou de valer (ex.: o aluno marcou a disciplina como cursada ou
	 * desmarcou um pré-requisito depois de salvar). Não conta para desbloqueio nem créditos.
	 */
	public record ProblemaPlanejamento(int semestre, Long disciplinaId, String codigo, Motivo motivo,
			List<String> preRequisitosPendentes, String mensagem) {
	}

	/** Planejamento aberto: disciplinas por semestre simulado. */
	public record PlanejamentoDetalhe(PlanejamentoResumo planejamento, List<SemestrePlanejado> semestres,
			List<ProblemaPlanejamento> problemas) {
	}

	/** Semestre simulado no fluxograma: ids de disciplinas do fluxo. */
	public record SemestreSimulado(int numero, String semestreLetivo, List<Long> disponiveis,
			List<Long> selecionadas, List<Long> liberadas, int creditos, int creditosOptativos) {
	}

	/**
	 * Fluxograma do planejamento (HU10): o fluxo com os estados reais do aluno e, para cada
	 * semestre simulado, as disponíveis, as selecionadas e as que passam a ficar disponíveis.
	 */
	public record PlanejamentoFluxograma(PlanejamentoResumo planejamento, FluxoDetalhe fluxo,
			List<SemestreSimulado> semestres, List<Long> disponiveisAoFinal, List<Long> obrigatoriasPendentes,
			List<ProblemaPlanejamento> problemas) {
	}

	public enum SituacaoSemestre {
		CONCLUIDO, PLANEJADO
	}

	/**
	 * Um semestre do percurso (HU21). Os concluídos agrupam as obrigatórias cursadas pelo
	 * semestre do fluxo, rotulados para trás a partir do semestre inicial (arquitetura, 3.1).
	 */
	public record SemestrePrevisao(String semestreLetivo, SituacaoSemestre situacao, int quantidadeDisciplinas,
			int creditos) {
	}

	/**
	 * Previsão de formatura de um planejamento (HU21). {@code conclusaoPrevista} é o semestre
	 * letivo do último semestre planejado (nulo sem disciplina planejada); a duração conta os
	 * semestres concluídos e os planejados. {@code completo} é falso quando faltam créditos.
	 */
	public record PrevisaoFormatura(PlanejamentoResumo planejamento, String conclusaoPrevista,
			int duracaoSemestres, int quantidadeDisciplinas, List<SemestrePrevisao> semestres, Totais totais,
			boolean completo, List<DisciplinaPlanejada> obrigatoriasPendentes) {
	}
}
