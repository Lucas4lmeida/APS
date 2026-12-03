package br.aps.fluxograma.model.regras;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import br.aps.fluxograma.model.Situacao;
import br.aps.fluxograma.model.TipoDisciplina;

/**
 * Simulação de troca de fluxo (HU12): o que o aluno já fez no fluxo atual é levado para o fluxo
 * simulado pelas equivalências cadastradas (HU04).
 * <ul>
 * <li><b>Aproveitada:</b> disciplina do fluxo simulado com pelo menos uma equivalente marcada
 * (cursada ou cursando) no fluxo atual. Fica cursada se alguma origem está cursada; senão,
 * cursando. Pré-requisito externo é a mesma disciplina nos dois fluxos (de outro curso), então
 * é aproveitado pelo código, sem precisar de equivalência;</li>
 * <li><b>Pendente:</b> obrigatória do fluxo simulado que não foi aproveitada;</li>
 * <li><b>Sem equivalência:</b> marcada no fluxo atual e sem correspondente no simulado (é o que
 * o aluno perde ao trocar; a confirmação da HU13 mostra essa lista).</li>
 * </ul>
 * Não depende de JPA nem de Spring, para ser testada isoladamente.
 */
public final class SimulacaoTroca {

	private SimulacaoTroca() {
	}

	public record Item(long id, String codigo, TipoDisciplina tipo) {
	}

	/** Par de equivalência com a ponta do fluxo atual e a do simulado. */
	public record Par(long atual, long simulada) {
	}

	/** Disciplina aproveitada no fluxo simulado e de onde ela vem (vazio = externa pelo código). */
	public record Aproveitada(long simulada, Situacao situacao, List<Long> origens, boolean porEquivalencia) {
	}

	/** Listas na ordem recebida das disciplinas (a do fluxo). */
	public record Resultado(List<Aproveitada> aproveitadas, List<Long> pendentes, List<Long> semEquivalencia) {
	}

	public static Resultado calcular(Map<Long, Situacao> marcacoesAtuais, List<Item> atuais, List<Item> simuladas,
			List<Par> equivalencias) {
		Map<Long, Set<Long>> origensPorSimulada = new LinkedHashMap<>();
		Set<Long> levadas = new LinkedHashSet<>();
		for (Par par : equivalencias) {
			if (marcacoesAtuais.containsKey(par.atual())) {
				origensPorSimulada.computeIfAbsent(par.simulada(), k -> new LinkedHashSet<>()).add(par.atual());
				levadas.add(par.atual());
			}
		}

		// Pré-requisito externo cumprido: mesma disciplina (mesmo código) no fluxo simulado
		Map<String, Long> externasSimuladas = new LinkedHashMap<>();
		simuladas.stream()
			.filter(s -> s.tipo() == TipoDisciplina.EXTERNA)
			.forEach(s -> externasSimuladas.put(s.codigo(), s.id()));
		Map<Long, Long> externaLevadaPara = new LinkedHashMap<>();
		for (Item atual : atuais) {
			Long destino = externasSimuladas.get(atual.codigo());
			if (atual.tipo() == TipoDisciplina.EXTERNA && destino != null && marcacoesAtuais.containsKey(atual.id())) {
				externaLevadaPara.put(destino, atual.id());
				levadas.add(atual.id());
			}
		}

		List<Aproveitada> aproveitadas = new ArrayList<>();
		List<Long> pendentes = new ArrayList<>();
		for (Item simulada : simuladas) {
			Set<Long> origens = origensPorSimulada.getOrDefault(simulada.id(), Set.of());
			Long externa = externaLevadaPara.get(simulada.id());
			if (!origens.isEmpty()) {
				aproveitadas.add(new Aproveitada(simulada.id(), situacao(origens, marcacoesAtuais),
						List.copyOf(origens), true));
			}
			else if (externa != null) {
				aproveitadas.add(new Aproveitada(simulada.id(), marcacoesAtuais.get(externa), List.of(externa), false));
			}
			else if (simulada.tipo() == TipoDisciplina.OBRIGATORIA) {
				pendentes.add(simulada.id());
			}
		}

		List<Long> semEquivalencia = atuais.stream()
			.map(Item::id)
			.filter(marcacoesAtuais::containsKey)
			.filter(id -> !levadas.contains(id))
			.toList();
		return new Resultado(aproveitadas, pendentes, semEquivalencia);
	}

	private static Situacao situacao(Set<Long> origens, Map<Long, Situacao> marcacoes) {
		return origens.stream().anyMatch(o -> marcacoes.get(o) == Situacao.CURSADA) ? Situacao.CURSADA
				: Situacao.CURSANDO;
	}
}
