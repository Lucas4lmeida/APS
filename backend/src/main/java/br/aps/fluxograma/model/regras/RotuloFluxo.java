package br.aps.fluxograma.model.regras;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import br.aps.fluxograma.model.StatusFluxo;

/**
 * Rótulo calculado de um fluxo (docs/arquitetura.md, seção 3.1):
 * <ul>
 * <li><b>Atual</b>: publicado, o de vigência mais recente;</li>
 * <li><b>Em acompanhamento</b>: os demais publicados, ainda seguidos por alunos;</li>
 * <li><b>Rascunho</b>: não publicado (só a coordenação vê).</li>
 * </ul>
 * Publicar uma matriz nova a torna a atual na hora, mesmo que a vigência comece num semestre
 * futuro: não há rótulo de prévia.
 */
public enum RotuloFluxo {
	RASCUNHO,
	ATUAL,
	EM_ACOMPANHAMENTO;

	/** Dados de um fluxo do curso necessários para o cálculo. */
	public record Entrada(long fluxoId, StatusFluxo status, SemestreLetivo vigenciaInicio) {
	}

	/** Calcula o rótulo de cada fluxo de um mesmo curso. */
	public static Map<Long, RotuloFluxo> calcular(Collection<Entrada> fluxosDoCurso) {
		Optional<SemestreLetivo> vigenciaDoAtual = fluxosDoCurso.stream()
			.filter(f -> f.status() == StatusFluxo.PUBLICADO)
			.map(Entrada::vigenciaInicio)
			.max(SemestreLetivo::compareTo);

		Map<Long, RotuloFluxo> rotulos = new HashMap<>();
		for (Entrada f : fluxosDoCurso) {
			RotuloFluxo rotulo;
			if (f.status() != StatusFluxo.PUBLICADO) {
				rotulo = RASCUNHO;
			}
			else if (vigenciaDoAtual.isPresent() && f.vigenciaInicio().equals(vigenciaDoAtual.get())) {
				rotulo = ATUAL;
			}
			else {
				rotulo = EM_ACOMPANHAMENTO;
			}
			rotulos.put(f.fluxoId(), rotulo);
		}
		return rotulos;
	}
}
