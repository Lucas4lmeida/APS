package br.aps.fluxograma.dto;

import java.util.List;

import br.aps.fluxograma.dto.FluxoDtos.FluxoDetalhe;
import br.aps.fluxograma.model.Situacao;
import br.aps.fluxograma.model.TipoDisciplina;
import br.aps.fluxograma.model.regras.ResumoProgresso;
import br.aps.fluxograma.model.regras.RotuloFluxo;

/** Simulação de troca de fluxo (HU12) e dados para a confirmação (HU13). */
public final class TrocaFluxoDtos {

	private TrocaFluxoDtos() {
	}

	public record DisciplinaTroca(Long id, String codigo, String nome, int creditos, TipoDisciplina tipo,
			Integer semestre) {
	}

	public record FluxoTroca(Long id, String nome, String vigenciaInicio, RotuloFluxo rotulo) {
	}

	/**
	 * Disciplina do fluxo simulado que o aluno já cumpre. {@code origens}: as do fluxo atual que
	 * levam a ela. {@code porEquivalencia} falso = pré-requisito externo, aproveitado pelo código.
	 */
	public record Aproveitada(DisciplinaTroca disciplina, Situacao situacao, boolean porEquivalencia,
			List<DisciplinaTroca> origens) {
	}

	/** Marcada no fluxo atual e sem correspondente no simulado: não vai junto na troca. */
	public record SemEquivalencia(DisciplinaTroca disciplina, Situacao situacao) {
	}

	/**
	 * {@code fluxoSimulado} vem com os estados que o aluno teria nele (aproveitadas como cursadas
	 * ou cursando), e {@code resumo} é o mesmo cálculo da Matriz (HU08) nesse fluxo.
	 */
	public record SimulacaoTrocaResposta(FluxoTroca fluxoAtual, FluxoDetalhe fluxoSimulado, ResumoProgresso resumo,
			List<Aproveitada> aproveitadas, List<DisciplinaTroca> pendentes, List<SemEquivalencia> semEquivalencia) {
	}
}
