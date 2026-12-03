package br.aps.fluxograma.model.regras;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import br.aps.fluxograma.model.Situacao;
import br.aps.fluxograma.model.TipoDisciplina;
import br.aps.fluxograma.model.regras.SimulacaoTroca.Aproveitada;
import br.aps.fluxograma.model.regras.SimulacaoTroca.Item;
import br.aps.fluxograma.model.regras.SimulacaoTroca.Par;
import br.aps.fluxograma.model.regras.SimulacaoTroca.Resultado;

class SimulacaoTrocaTest {

	private static final TipoDisciplina OBR = TipoDisciplina.OBRIGATORIA;

	// Fluxo atual: 1 Cálculo I, 2 Algoritmos, 3 Física, 4 Redes, 5 MT01 (externa)
	private static final List<Item> ATUAIS = List.of(new Item(1, "A1", OBR), new Item(2, "A2", OBR),
			new Item(3, "A3", OBR), new Item(4, "A4", OBR), new Item(5, "MT01", TipoDisciplina.EXTERNA));

	// Fluxo simulado: 11 Cálculo, 12 Programação, 13 Física, 14 Optativa, 15 MT01 (externa)
	private static final List<Item> SIMULADAS = List.of(new Item(11, "B1", OBR), new Item(12, "B2", OBR),
			new Item(13, "B3", OBR), new Item(14, "OP", TipoDisciplina.OPTATIVA),
			new Item(15, "MT01", TipoDisciplina.EXTERNA));

	@Test
	@DisplayName("Aproveita pelas equivalências; o que não tem par vira pendente ou sem equivalência")
	void aproveitadasPendentesESemEquivalencia() {
		Resultado r = SimulacaoTroca.calcular(Map.of(1L, Situacao.CURSADA, 2L, Situacao.CURSANDO, 4L, Situacao.CURSADA),
				ATUAIS, SIMULADAS, List.of(new Par(1, 11), new Par(2, 12), new Par(3, 13)));

		assertThat(r.aproveitadas()).containsExactly(new Aproveitada(11, Situacao.CURSADA, List.of(1L), true),
				new Aproveitada(12, Situacao.CURSANDO, List.of(2L), true));
		// 13 tem equivalência, mas a origem (3) não foi cursada; optativa não fica pendente
		assertThat(r.pendentes()).containsExactly(13L);
		assertThat(r.semEquivalencia()).containsExactly(4L);
	}

	@Test
	@DisplayName("Várias origens para a mesma disciplina: cursada se alguma estiver cursada")
	void variasOrigens() {
		Resultado r = SimulacaoTroca.calcular(Map.of(1L, Situacao.CURSANDO, 2L, Situacao.CURSADA), ATUAIS, SIMULADAS,
				List.of(new Par(1, 11), new Par(2, 11), new Par(2, 14)));

		assertThat(r.aproveitadas()).containsExactly(new Aproveitada(11, Situacao.CURSADA, List.of(1L, 2L), true),
				new Aproveitada(14, Situacao.CURSADA, List.of(2L), true));
		assertThat(r.semEquivalencia()).isEmpty();
	}

	@Test
	@DisplayName("Pré-requisito externo cumprido é aproveitado pelo código, sem equivalência")
	void externaPeloCodigo() {
		Resultado r = SimulacaoTroca.calcular(Map.of(5L, Situacao.CURSADA), ATUAIS, SIMULADAS, List.of());

		assertThat(r.aproveitadas()).containsExactly(new Aproveitada(15, Situacao.CURSADA, List.of(5L), false));
		assertThat(r.semEquivalencia()).isEmpty();
		assertThat(r.pendentes()).containsExactly(11L, 12L, 13L);
	}

	@Test
	@DisplayName("Sem marcações, nada é aproveitado e todas as obrigatórias ficam pendentes")
	void semMarcacoes() {
		Resultado r = SimulacaoTroca.calcular(Map.of(), ATUAIS, SIMULADAS, List.of(new Par(1, 11)));

		assertThat(r.aproveitadas()).isEmpty();
		assertThat(r.pendentes()).containsExactly(11L, 12L, 13L);
		assertThat(r.semEquivalencia()).isEmpty();
	}
}
