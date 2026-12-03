package br.aps.fluxograma.model.regras;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import br.aps.fluxograma.model.TipoDisciplina;

/**
 * Avisos do editor de fluxo (HU20; docs/arquitetura.md, seção 5). Com qualquer aviso o fluxo
 * não pode ser publicado:
 * <ul>
 * <li>obrigatória no mesmo semestre ou em semestre anterior ao de um pré-requisito obrigatório;</li>
 * <li>pré-requisito vindo do CSV que não foi encontrado (externa pendente), até o coordenador
 * confirmá-lo como externo ou corrigir o pré-requisito;</li>
 * <li>fluxo sem nenhuma obrigatória (não há matriz para publicar).</li>
 * </ul>
 * Não depende de JPA nem de Spring, para ser testada isoladamente.
 */
public final class AvisosFluxo {

	private AvisosFluxo() {
	}

	public enum Tipo {
		PRE_REQUISITO_FORA_DE_ORDEM,
		EXTERNA_PENDENTE,
		SEM_DISCIPLINAS
	}

	public record Item(long id, String codigo, TipoDisciplina tipo, Integer semestre, boolean pendente,
			Set<Long> preRequisitos) {
	}

	/** {@code disciplinaId}: a disciplina a corrigir; {@code preRequisitoId}: o pré-requisito envolvido. */
	public record Aviso(Tipo tipo, Long disciplinaId, String codigo, Long preRequisitoId, String mensagem) {
	}

	/** Na ordem do fluxo recebida: primeiro os de ordem, depois as externas pendentes. */
	public static List<Aviso> calcular(List<Item> itens) {
		Map<Long, Item> porId = itens.stream().collect(Collectors.toMap(Item::id, Function.identity()));
		List<Aviso> avisos = new ArrayList<>();

		if (itens.stream().noneMatch(i -> i.tipo() == TipoDisciplina.OBRIGATORIA)) {
			avisos.add(new Aviso(Tipo.SEM_DISCIPLINAS, null, null, null,
					"O fluxo ainda não tem disciplinas obrigatórias"));
		}

		for (Item d : itens) {
			if (d.tipo() != TipoDisciplina.OBRIGATORIA) {
				continue;
			}
			for (Long requisitoId : d.preRequisitos()) {
				Item r = porId.get(requisitoId);
				if (r != null && r.tipo() == TipoDisciplina.OBRIGATORIA && r.semestre() >= d.semestre()) {
					String onde = r.semestre().equals(d.semestre()) ? "no mesmo semestre"
							: "no " + r.semestre() + "º semestre";
					avisos.add(new Aviso(Tipo.PRE_REQUISITO_FORA_DE_ORDEM, d.id(), d.codigo(), r.id(),
							d.codigo() + " (" + d.semestre() + "º semestre) exige " + r.codigo() + ", que está " + onde
									+ ": o pré-requisito precisa vir num semestre anterior"));
				}
			}
		}

		for (Item e : itens) {
			if (e.tipo() == TipoDisciplina.EXTERNA && e.pendente()) {
				List<String> quemExige = itens.stream()
					.filter(d -> d.preRequisitos().contains(e.id()))
					.map(Item::codigo)
					.toList();
				String de = quemExige.isEmpty() ? "" : " (pré-requisito de " + String.join(", ", quemExige) + ")";
				avisos.add(new Aviso(Tipo.EXTERNA_PENDENTE, e.id(), e.codigo(), null, e.codigo()
						+ " veio do CSV e não existe neste fluxo" + de
						+ ": confirme como pré-requisito externo ou corrija o pré-requisito"));
			}
		}
		return avisos;
	}
}
