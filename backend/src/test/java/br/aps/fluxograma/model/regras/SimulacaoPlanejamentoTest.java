package br.aps.fluxograma.model.regras;

import static br.aps.fluxograma.model.TipoDisciplina.EXTERNA;
import static br.aps.fluxograma.model.TipoDisciplina.OBRIGATORIA;
import static br.aps.fluxograma.model.TipoDisciplina.OPTATIVA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import br.aps.fluxograma.model.Situacao;
import br.aps.fluxograma.model.regras.SimulacaoPlanejamento.Item;
import br.aps.fluxograma.model.regras.SimulacaoPlanejamento.Motivo;
import br.aps.fluxograma.model.regras.SimulacaoPlanejamento.Resultado;
import br.aps.fluxograma.model.regras.SimulacaoPlanejamento.Semestre;

class SimulacaoPlanejamentoTest {

	// Trecho do fluxo 2023.1: CC117 Cálculo I → CC122 Cálculo II → CC128 Cálculo III;
	// CC116 Discreta → CC125 Lógica; COMBINADA exige Cálculo II e Lógica
	private static final long CALCULO_I = 117;

	private static final long CALCULO_II = 122;

	private static final long CALCULO_III = 128;

	private static final long DISCRETA = 116;

	private static final long LOGICA = 125;

	private static final long COMBINADA = 900;

	private static final long EXTERNA_CT904 = 904;

	private static final long PADROES = 983; // optativa que exige EXT:CT904

	private static final long AACC = 179; // optativa sem pré-requisito, 12 créditos

	private static final List<Item> FLUXO = List.of(
			new Item(CALCULO_I, OBRIGATORIA, 4, Set.of()),
			new Item(DISCRETA, OBRIGATORIA, 4, Set.of()),
			new Item(CALCULO_II, OBRIGATORIA, 4, Set.of(CALCULO_I)),
			new Item(LOGICA, OBRIGATORIA, 4, Set.of(DISCRETA)),
			new Item(CALCULO_III, OBRIGATORIA, 4, Set.of(CALCULO_II)),
			new Item(COMBINADA, OBRIGATORIA, 4, Set.of(CALCULO_II, LOGICA)),
			new Item(AACC, OPTATIVA, 12, Set.of()),
			new Item(PADROES, OPTATIVA, 4, Set.of(EXTERNA_CT904)),
			new Item(EXTERNA_CT904, EXTERNA, 0, Set.of()));

	private static final int OPTATIVOS_EXIGIDOS = 8;

	private static Resultado simular(Map<Long, Situacao> marcacoes, List<List<Long>> selecao) {
		return SimulacaoPlanejamento.simular(FLUXO, marcacoes, selecao, OPTATIVOS_EXIGIDOS);
	}

	@Test
	@DisplayName("1º semestre: disponíveis incluem optativas, não as externas; total de créditos selecionados")
	void primeiroSemestre() {
		Resultado r = simular(Map.of(), List.of(List.of(CALCULO_I, AACC)));

		Semestre primeiro = r.semestres().get(0);
		assertThat(primeiro.disponiveis()).containsExactly(CALCULO_I, DISCRETA, AACC);
		assertThat(primeiro.selecionadas()).containsExactly(CALCULO_I, AACC);
		assertThat(primeiro.creditos()).isEqualTo(16);
		assertThat(primeiro.creditosOptativos()).isEqualTo(12);
		assertThat(primeiro.liberadas()).containsExactly(CALCULO_II);
		assertThat(r.valido()).isTrue();
	}

	@Test
	@DisplayName("Selecionadas em semestres anteriores contam como concluídas para desbloquear")
	void avancaSemestreASemestre() {
		Resultado r = simular(Map.of(), List.of(List.of(CALCULO_I, DISCRETA), List.of(CALCULO_II, LOGICA),
				List.of(CALCULO_III, COMBINADA)));

		assertThat(r.valido()).isTrue();
		assertThat(r.semestres().get(0).liberadas()).containsExactly(CALCULO_II, LOGICA);
		assertThat(r.semestres().get(1).disponiveis()).containsExactly(CALCULO_II, LOGICA, AACC);
		assertThat(r.semestres().get(1).liberadas()).containsExactly(CALCULO_III, COMBINADA);
		assertThat(r.disponiveisAoFinal()).containsExactly(AACC);
		assertThat(r.obrigatoriasPendentes()).isEmpty();
	}

	@Test
	@DisplayName("Pré-requisito no mesmo semestre não libera; pré-requisito múltiplo exige todos")
	void mesmoSemestreNaoLibera() {
		Resultado r = simular(Map.of(), List.of(List.of(CALCULO_I, CALCULO_II)));

		assertThat(r.valido()).isFalse();
		assertThat(r.problemas()).singleElement().satisfies(p -> {
			assertThat(p.semestre()).isEqualTo(1);
			assertThat(p.disciplinaId()).isEqualTo(CALCULO_II);
			assertThat(p.motivo()).isEqualTo(Motivo.PRE_REQUISITOS_PENDENTES);
			assertThat(p.preRequisitosPendentes()).containsExactly(CALCULO_I);
		});
		// A seleção inválida não conta para créditos nem desbloqueio
		assertThat(r.semestres().get(0).selecionadas()).containsExactly(CALCULO_I);
		assertThat(r.semestres().get(0).creditos()).isEqualTo(4);

		Resultado combinada = simular(Map.of(), List.of(List.of(CALCULO_I, DISCRETA), List.of(CALCULO_II),
				List.of(COMBINADA)));
		assertThat(combinada.problemas()).singleElement()
			.satisfies(p -> assertThat(p.preRequisitosPendentes()).containsExactly(LOGICA));
	}

	@Test
	@DisplayName("Cursando conta como concluída desde o 1º semestre simulado e não é selecionável")
	void cursandoContaComoConcluida() {
		Map<Long, Situacao> marcacoes = Map.of(CALCULO_I, Situacao.CURSADA, CALCULO_II, Situacao.CURSANDO);
		Resultado r = simular(marcacoes, List.of(List.of(CALCULO_III)));

		assertThat(r.valido()).isTrue();
		assertThat(r.semestres().get(0).disponiveis()).containsExactly(DISCRETA, CALCULO_III, AACC)
			.doesNotContain(CALCULO_I, CALCULO_II);

		Resultado invalido = simular(marcacoes, List.of(List.of(CALCULO_I, CALCULO_II)));
		assertThat(invalido.problemas()).extracting(SimulacaoPlanejamento.Problema::motivo)
			.containsExactly(Motivo.JA_CURSADA, Motivo.JA_CURSANDO);
	}

	@Test
	@DisplayName("Externa não entra no planejamento e só libera quando cumprida; repetidas são recusadas")
	void externaERepetida() {
		Resultado r = simular(Map.of(), List.of(List.of(EXTERNA_CT904, CALCULO_I), List.of(CALCULO_I)));
		assertThat(r.problemas()).extracting(SimulacaoPlanejamento.Problema::motivo)
			.containsExactly(Motivo.EXTERNA, Motivo.REPETIDA);

		Resultado cumprida = simular(Map.of(EXTERNA_CT904, Situacao.CURSADA), List.of(List.of(PADROES)));
		assertThat(cumprida.valido()).isTrue();
	}

	@Test
	@DisplayName("Totais: optativos acima do exigido não contam no total; pendentes = total − tudo o mais")
	void totais() {
		Map<Long, Situacao> marcacoes = Map.of(CALCULO_I, Situacao.CURSADA, DISCRETA, Situacao.CURSANDO);
		Resultado r = simular(marcacoes, List.of(List.of(CALCULO_II, LOGICA, AACC)));

		SimulacaoPlanejamento.Totais t = r.totais();
		assertThat(t.totalCreditosExigidos()).isEqualTo(24 + 8);
		assertThat(t.creditosConcluidos()).isEqualTo(4);
		assertThat(t.creditosCursando()).isEqualTo(4);
		assertThat(t.creditosPlanejados()).isEqualTo(8 + 8); // AACC tem 12, mas só 8 são exigidos
		assertThat(t.creditosPendentes()).isEqualTo(8);
		assertThat(t.creditosOptativosPlanejados()).isEqualTo(12);
		assertThat(t.creditosOptativosFaltantes()).isZero();
		assertThat(r.obrigatoriasPendentes()).containsExactly(CALCULO_III, COMBINADA);
	}

	@Test
	@DisplayName("Sem semestres: nada planejado e as disponíveis de agora ficam para o próximo")
	void vazio() {
		Resultado r = simular(Map.of(), List.of());
		assertThat(r.semestres()).isEmpty();
		assertThat(r.disponiveisAoFinal()).containsExactly(CALCULO_I, DISCRETA, AACC);
		assertThat(r.totais().creditosPendentes()).isEqualTo(32);
	}

	@Test
	@DisplayName("Disciplina fora do fluxo é erro de programação")
	void foraDoFluxo() {
		assertThatThrownBy(() -> simular(Map.of(), List.of(List.of(12345L))))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("Semestre letivo somado: 2026.2 + 1 = 2027.1")
	void somarSemestreLetivo() {
		SemestreLetivo s = SemestreLetivo.parse("2026.2");
		assertThat(s.somar(0)).hasToString("2026.2");
		assertThat(s.somar(1)).hasToString("2027.1");
		assertThat(s.somar(4)).hasToString("2028.2");
		assertThat(SemestreLetivo.parse("2026.1").somar(-1)).hasToString("2025.2");
	}
}
