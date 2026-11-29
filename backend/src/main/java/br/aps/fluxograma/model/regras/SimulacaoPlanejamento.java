package br.aps.fluxograma.model.regras;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import br.aps.fluxograma.model.Situacao;
import br.aps.fluxograma.model.TipoDisciplina;

/**
 * Simulação de um planejamento semestre a semestre (docs/arquitetura.md, seção 5; HU10, HU15).
 * <ul>
 * <li>No semestre simulado <i>k</i> contam como concluídas as cursadas, as cursando e as
 * selecionadas nos semestres 1..<i>k</i>−1;</li>
 * <li>selecionáveis no semestre <i>k</i> = as que não estão concluídas nem selecionadas antes e
 * têm <b>todos</b> os pré-requisitos (inclusive externos) concluídos — optativas também;</li>
 * <li>pré-requisitos externos não entram no planejamento: só liberam quando marcados como
 * cumpridos (CURSADA).</li>
 * </ul>
 * Uma seleção que não respeita a regra vira um {@link Problema} e não conta para desbloqueio
 * nem créditos. Não depende de JPA nem de Spring, para ser testada isoladamente.
 */
public final class SimulacaoPlanejamento {

	private SimulacaoPlanejamento() {
	}

	/** Disciplina do fluxo com o necessário para a simulação. */
	public record Item(long id, TipoDisciplina tipo, int creditos, Set<Long> preRequisitos) {
		public Item {
			preRequisitos = Collections.unmodifiableSet(new LinkedHashSet<>(preRequisitos));
		}

		boolean optativa() {
			return tipo == TipoDisciplina.OPTATIVA;
		}
	}

	public enum Motivo {
		/** Já está cursada. */
		JA_CURSADA,
		/** Está cursando: já conta como concluída a partir do 1º semestre simulado. */
		JA_CURSANDO,
		/** Pré-requisito externo: não pertence ao fluxo. */
		EXTERNA,
		/** Selecionada em mais de um semestre (ou duas vezes no mesmo). */
		REPETIDA,
		/** Algum pré-requisito não está concluído até o semestre anterior. */
		PRE_REQUISITOS_PENDENTES
	}

	/** Seleção inválida no semestre simulado {@code semestre} (1 = primeiro). */
	public record Problema(int semestre, long disciplinaId, Motivo motivo, List<Long> preRequisitosPendentes) {
	}

	/**
	 * Um semestre simulado: as disponíveis no início dele (inclusive as que foram selecionadas),
	 * as selecionadas válidas e as que passam a ficar disponíveis depois dele.
	 */
	public record Semestre(int numero, List<Long> disponiveis, List<Long> selecionadas, List<Long> liberadas,
			int creditos, int creditosOptativos) {
	}

	/**
	 * Créditos ao fim do planejamento. Concluídos = cursadas; cursando; planejados = selecionadas
	 * válidas. Total exigido = obrigatórias + optativos exigidos; créditos optativos acima do
	 * exigido não contam no total (contam nos campos {@code creditosOptativos*}).
	 * Pendentes = total exigido − (concluídos + cursando + planejados).
	 */
	public record Totais(int totalCreditosExigidos, int creditosConcluidos, int creditosCursando,
			int creditosPlanejados, int creditosPendentes, int creditosOptativosExigidos,
			int creditosOptativosConcluidos, int creditosOptativosCursando, int creditosOptativosPlanejados,
			int creditosOptativosFaltantes) {
	}

	/**
	 * @param disponiveisAoFinal o que ficaria disponível num próximo semestre simulado
	 * @param obrigatoriasPendentes obrigatórias que não estão cursadas, cursando nem planejadas
	 */
	public record Resultado(List<Semestre> semestres, List<Long> disponiveisAoFinal,
			List<Long> obrigatoriasPendentes, List<Problema> problemas, Totais totais) {

		public boolean valido() {
			return problemas.isEmpty();
		}
	}

	/**
	 * @param disciplinas todas as disciplinas do fluxo, na ordem em que as listas devem sair
	 * @param marcacoes cursadas e cursando do aluno no fluxo
	 * @param selecao ids selecionados em cada semestre simulado (índice 0 = 1º semestre)
	 * @param creditosOptativosExigidos créditos optativos exigidos pelo fluxo
	 */
	public static Resultado simular(List<Item> disciplinas, Map<Long, Situacao> marcacoes, List<List<Long>> selecao,
			int creditosOptativosExigidos) {
		Map<Long, Item> porId = new HashMap<>();
		for (Item item : disciplinas) {
			porId.put(item.id(), item);
		}

		Set<Long> concluidas = new HashSet<>(marcacoes.keySet());
		Set<Long> jaSelecionadas = new HashSet<>();
		List<Semestre> semestres = new ArrayList<>();
		List<Problema> problemas = new ArrayList<>();
		List<Long> disponiveis = disponiveis(disciplinas, concluidas);
		int obrigatoriosPlanejados = 0;
		int optativosPlanejados = 0;

		for (int i = 0; i < selecao.size(); i++) {
			int numero = i + 1;
			List<Long> validas = new ArrayList<>();
			for (Long id : selecao.get(i)) {
				Item item = porId.get(id);
				if (item == null) {
					throw new IllegalArgumentException("Disciplina fora do fluxo: " + id);
				}
				Problema problema = problema(numero, item, marcacoes, concluidas, jaSelecionadas);
				jaSelecionadas.add(id);
				if (problema != null) {
					problemas.add(problema);
					continue;
				}
				validas.add(id);
			}

			int creditos = 0;
			int creditosOptativos = 0;
			for (Long id : validas) {
				Item item = porId.get(id);
				creditos += item.creditos();
				if (item.optativa()) {
					creditosOptativos += item.creditos();
				}
			}
			obrigatoriosPlanejados += creditos - creditosOptativos;
			optativosPlanejados += creditosOptativos;

			concluidas.addAll(validas);
			List<Long> proximas = disponiveis(disciplinas, concluidas);
			Set<Long> antes = new HashSet<>(disponiveis);
			List<Long> liberadas = proximas.stream().filter(id -> !antes.contains(id)).toList();
			semestres.add(new Semestre(numero, disponiveis, ordenar(disciplinas, validas), liberadas, creditos,
					creditosOptativos));
			disponiveis = proximas;
		}

		List<Long> obrigatoriasPendentes = disciplinas.stream()
			.filter(d -> d.tipo() == TipoDisciplina.OBRIGATORIA && !concluidas.contains(d.id()))
			.map(Item::id)
			.toList();
		Totais totais = totais(disciplinas, marcacoes, creditosOptativosExigidos, obrigatoriosPlanejados,
				optativosPlanejados);
		return new Resultado(List.copyOf(semestres), disponiveis, obrigatoriasPendentes, List.copyOf(problemas),
				totais);
	}

	private static Problema problema(int numero, Item item, Map<Long, Situacao> marcacoes, Set<Long> concluidas,
			Set<Long> jaSelecionadas) {
		Situacao marcada = marcacoes.get(item.id());
		if (marcada == Situacao.CURSADA) {
			return new Problema(numero, item.id(), Motivo.JA_CURSADA, List.of());
		}
		if (marcada == Situacao.CURSANDO) {
			return new Problema(numero, item.id(), Motivo.JA_CURSANDO, List.of());
		}
		if (item.tipo() == TipoDisciplina.EXTERNA) {
			return new Problema(numero, item.id(), Motivo.EXTERNA, List.of());
		}
		if (jaSelecionadas.contains(item.id())) {
			return new Problema(numero, item.id(), Motivo.REPETIDA, List.of());
		}
		List<Long> pendentes = item.preRequisitos().stream().filter(r -> !concluidas.contains(r)).toList();
		if (!pendentes.isEmpty()) {
			return new Problema(numero, item.id(), Motivo.PRE_REQUISITOS_PENDENTES, pendentes);
		}
		return null;
	}

	/** Selecionáveis: fora das concluídas, não externas e com todos os pré-requisitos concluídos. */
	private static List<Long> disponiveis(List<Item> disciplinas, Set<Long> concluidas) {
		return disciplinas.stream()
			.filter(d -> d.tipo() != TipoDisciplina.EXTERNA)
			.filter(d -> !concluidas.contains(d.id()))
			.filter(d -> concluidas.containsAll(d.preRequisitos()))
			.map(Item::id)
			.toList();
	}

	private static List<Long> ordenar(List<Item> disciplinas, List<Long> ids) {
		Set<Long> conjunto = new HashSet<>(ids);
		return disciplinas.stream().map(Item::id).filter(conjunto::contains).toList();
	}

	private static Totais totais(List<Item> disciplinas, Map<Long, Situacao> marcacoes, int optativosExigidos,
			int obrigatoriosPlanejados, int optativosPlanejados) {
		int obrigatoriosExigidos = 0;
		int obrigatoriosCursados = 0;
		int obrigatoriosCursando = 0;
		int optativosCursados = 0;
		int optativosCursando = 0;
		for (Item d : disciplinas) {
			if (d.tipo() == TipoDisciplina.EXTERNA) {
				continue;
			}
			Situacao situacao = marcacoes.get(d.id());
			if (d.tipo() == TipoDisciplina.OBRIGATORIA) {
				obrigatoriosExigidos += d.creditos();
				if (situacao == Situacao.CURSADA) {
					obrigatoriosCursados += d.creditos();
				}
				else if (situacao == Situacao.CURSANDO) {
					obrigatoriosCursando += d.creditos();
				}
			}
			else if (situacao == Situacao.CURSADA) {
				optativosCursados += d.creditos();
			}
			else if (situacao == Situacao.CURSANDO) {
				optativosCursando += d.creditos();
			}
		}

		// Optativos contam no total só até o exigido, na ordem: cursados, cursando, planejados
		int optativosAteCursados = Math.min(optativosCursados, optativosExigidos);
		int optativosAteCursando = Math.min(optativosCursados + optativosCursando, optativosExigidos);
		int optativosAtePlanejados = Math.min(optativosCursados + optativosCursando + optativosPlanejados,
				optativosExigidos);

		int total = obrigatoriosExigidos + optativosExigidos;
		int concluidos = obrigatoriosCursados + optativosAteCursados;
		int cursando = obrigatoriosCursando + (optativosAteCursando - optativosAteCursados);
		int planejados = obrigatoriosPlanejados + (optativosAtePlanejados - optativosAteCursando);
		int pendentes = Math.max(0, total - concluidos - cursando - planejados);
		int optativosFaltantes = Math.max(0,
				optativosExigidos - optativosCursados - optativosCursando - optativosPlanejados);
		return new Totais(total, concluidos, cursando, planejados, pendentes, optativosExigidos, optativosCursados,
				optativosCursando, optativosPlanejados, optativosFaltantes);
	}
}
