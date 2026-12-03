package br.aps.fluxograma.model.regras;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import br.aps.fluxograma.model.TipoDisciplina;
import br.aps.fluxograma.model.regras.AvisosFluxo.Aviso;
import br.aps.fluxograma.model.regras.AvisosFluxo.Item;
import br.aps.fluxograma.model.regras.AvisosFluxo.Tipo;

class AvisosFluxoTest {

	private static Item obrigatoria(long id, String codigo, int semestre, Long... requisitos) {
		return new Item(id, codigo, TipoDisciplina.OBRIGATORIA, semestre, false, Set.of(requisitos));
	}

	@Test
	@DisplayName("Pré-requisito no mesmo semestre ou depois gera aviso; antes, não")
	void ordemDosPreRequisitos() {
		List<Aviso> avisos = AvisosFluxo.calcular(List.of(obrigatoria(1, "A1", 1), obrigatoria(2, "A2", 2, 1L),
				obrigatoria(3, "A3", 2, 2L), obrigatoria(4, "A4", 1, 3L)));

		assertThat(avisos).extracting(Aviso::tipo, Aviso::disciplinaId, Aviso::preRequisitoId)
			.containsExactly(tuple(Tipo.PRE_REQUISITO_FORA_DE_ORDEM, 3L, 2L),
					tuple(Tipo.PRE_REQUISITO_FORA_DE_ORDEM, 4L, 3L));
		assertThat(avisos.get(0).mensagem()).isEqualTo(
				"A3 (2º semestre) exige A2, que está no mesmo semestre: o pré-requisito precisa vir num semestre anterior");
		assertThat(avisos.get(1).mensagem()).contains("que está no 2º semestre");
	}

	@Test
	@DisplayName("Externa pendente gera aviso com quem a exige; confirmada, não; optativa não tem ordem")
	void externasEOptativas() {
		List<Aviso> avisos = AvisosFluxo.calcular(List.of(obrigatoria(1, "A1", 3, 5L, 6L, 7L),
				new Item(5, "ZZ999", TipoDisciplina.EXTERNA, null, true, Set.of()),
				new Item(6, "MT01", TipoDisciplina.EXTERNA, null, false, Set.of()),
				new Item(7, "OP1", TipoDisciplina.OPTATIVA, null, false, Set.of())));

		assertThat(avisos).hasSize(1);
		assertThat(avisos.get(0).tipo()).isEqualTo(Tipo.EXTERNA_PENDENTE);
		assertThat(avisos.get(0).mensagem()).isEqualTo("ZZ999 veio do CSV e não existe neste fluxo "
				+ "(pré-requisito de A1): confirme como pré-requisito externo ou corrija o pré-requisito");
	}

	@Test
	@DisplayName("Fluxo sem obrigatórias não pode ser publicado")
	void semDisciplinas() {
		assertThat(AvisosFluxo.calcular(List.of())).extracting(Aviso::tipo).containsExactly(Tipo.SEM_DISCIPLINAS);
		assertThat(AvisosFluxo.calcular(List.of(obrigatoria(1, "A1", 1)))).isEmpty();
	}
}
