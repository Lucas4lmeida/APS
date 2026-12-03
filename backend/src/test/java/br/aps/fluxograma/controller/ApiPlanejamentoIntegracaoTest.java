package br.aps.fluxograma.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import br.aps.fluxograma.PostgresEmbutidoConfig;
import br.aps.fluxograma.model.regras.SemestreLetivo;

/**
 * Planejamentos e fluxograma simulado (HU10, HU11, HU15) contra o PostgreSQL embutido, com o
 * fluxo 2023.1 do seed de desenvolvimento (CSV de exemplo parcial: 116 créditos obrigatórios + 16 optativos).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles("dev")
class ApiPlanejamentoIntegracaoTest {

	private static final AtomicInteger SEQUENCIA = new AtomicInteger();

	@Autowired
	private MockMvc mvc;

	private record Sessao(long id, String token) {
	}

	@Test
	@DisplayName("HU10/HU11/HU15: salvar, listar, abrir, simular, renomear, principal e remover")
	void cicloCompleto() throws Exception {
		Sessao aluno = alunoComFluxo();
		Map<String, Integer> ids = ids(aluno);
		marcar(aluno, ids.get("CC117"), "CURSADA");
		marcar(aluno, ids.get("CC116"), "CURSANDO");

		autenticado(get("/alunos/" + aluno.id() + "/planejamentos"), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(0)));

		// CC122 exige CC117 (cursada); CC125 exige CC116 (cursando conta como concluída);
		// CC128 exige CC122, selecionada no semestre anterior; CL179 é optativa (12 créditos)
		String corpoA = semestres(ids, List.of(List.of("CC122", "CC125", "CL179"), List.of("CC128")));
		ResultActions criado = autenticado(json(post("/alunos/" + aluno.id() + "/planejamentos"),
				"{\"nome\": \"  Plano A \", \"principal\": true, " + corpoA + "}"), aluno)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.planejamento.nome").value("Plano A"))
			.andExpect(jsonPath("$.planejamento.principal").value(true))
			.andExpect(jsonPath("$.planejamento.quantidadeSemestres").value(2))
			.andExpect(jsonPath("$.planejamento.quantidadeDisciplinas").value(4))
			.andExpect(jsonPath("$.planejamento.valido").value(true))
			.andExpect(jsonPath("$.planejamento.totais.totalCreditosExigidos").value(132))
			.andExpect(jsonPath("$.planejamento.totais.creditosConcluidos").value(4))
			.andExpect(jsonPath("$.planejamento.totais.creditosCursando").value(4))
			.andExpect(jsonPath("$.planejamento.totais.creditosPlanejados").value(24))
			.andExpect(jsonPath("$.planejamento.totais.creditosPendentes").value(100))
			.andExpect(jsonPath("$.planejamento.totais.creditosOptativosFaltantes").value(4))
			.andExpect(jsonPath("$.semestres[0].creditos").value(20))
			.andExpect(jsonPath("$.semestres[0].creditosOptativos").value(12))
			.andExpect(jsonPath("$.problemas", hasSize(0)));
		assertThat(lista(criado, "$.semestres[0].disciplinas[*].codigo")).containsExactly("CC122", "CC125", "CL179");
		String corpo = criado.andReturn().getResponse().getContentAsString();
		long planoA = ((Number) JsonPath.read(corpo, "$.planejamento.id")).longValue();
		SemestreLetivo inicial = SemestreLetivo.parse(JsonPath.read(corpo, "$.planejamento.semestreInicial"));
		assertThat((String) JsonPath.read(corpo, "$.planejamento.conclusaoPrevista"))
			.isEqualTo(inicial.somar(1).toString());
		assertThat((String) JsonPath.read(corpo, "$.semestres[1].semestreLetivo")).isEqualTo(inicial.somar(1).toString());

		// Regra de desbloqueio: pré-requisito no mesmo semestre não vale → 409 com o semestre e a disciplina
		autenticado(json(post("/alunos/" + aluno.id() + "/planejamentos"),
				"{\"nome\": \"Inválido\", " + semestres(ids, List.of(List.of("CC122", "CC128"))) + "}"), aluno)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.erro").value("Algumas disciplinas não podem entrar no semestre simulado escolhido"))
			.andExpect(jsonPath("$.detalhes", hasSize(1)))
			.andExpect(jsonPath("$.detalhes[0].campo").value("semestres[0].disciplinas"))
			.andExpect(jsonPath("$.detalhes[0].mensagem",
					containsString("CC128 — Cálculo Diferenc. e Integral III em " + inicial + ": faltam os pré-requisitos CC122")));

		// Cursada e cursando não são selecionáveis
		autenticado(json(post("/alunos/" + aluno.id() + "/planejamentos"),
				"{\"nome\": \"Inválido\", " + semestres(ids, List.of(List.of("CC117", "CC116"))) + "}"), aluno)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes", hasSize(2)));

		// Nome repetido, nome vazio e disciplina de fora do fluxo
		autenticado(json(post("/alunos/" + aluno.id() + "/planejamentos"), "{\"nome\": \"Plano A\", \"semestres\": []}"),
				aluno)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes[0].campo").value("nome"));
		autenticado(json(post("/alunos/" + aluno.id() + "/planejamentos"), "{\"nome\": \"  \", \"semestres\": []}"),
				aluno)
			.andExpect(status().isBadRequest());
		autenticado(json(post("/alunos/" + aluno.id() + "/planejamentos"),
				"{\"nome\": \"Fora\", \"semestres\": [{\"disciplinas\": [999999]}]}"), aluno)
			.andExpect(status().isNotFound());

		// Um segundo plano marcado como principal tira o principal do primeiro
		ResultActions planoBCriado = autenticado(json(post("/alunos/" + aluno.id() + "/planejamentos"),
				"{\"nome\": \"Plano B\", \"principal\": true, \"semestres\": []}"), aluno)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.planejamento.conclusaoPrevista").doesNotExist());
		long planoB = ((Number) JsonPath.read(planoBCriado.andReturn().getResponse().getContentAsString(),
				"$.planejamento.id")).longValue();
		ResultActions lista = autenticado(get("/alunos/" + aluno.id() + "/planejamentos"), aluno)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(2)));
		assertThat(lista(lista, "$[*].nome")).containsExactly("Plano B", "Plano A");
		assertThat(lista(lista, "$[*].principal")).containsExactly(true, false);
		assertThat(lista(lista, "$[*].criadoEm")).doesNotContainNull();

		// Fluxograma simulado: disponíveis e liberadas por semestre
		String simulado = autenticado(get("/planejamentos/" + planoA + "/fluxograma"), aluno)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.semestres", hasSize(2)))
			.andReturn()
			.getResponse()
			.getContentAsString();
		Map<Integer, String> codigos = codigosPorId(ids);
		assertThat(codigos(simulado, "$.semestres[0].disponiveis", codigos)).contains("CC122", "CC125", "CC118",
				"CL179").doesNotContain("CC117", "CC116", "CC128");
		assertThat(codigos(simulado, "$.semestres[0].liberadas", codigos)).contains("CC128", "CC130", "CC131");
		assertThat(codigos(simulado, "$.semestres[1].selecionadas", codigos)).containsExactly("CC128");
		assertThat(codigos(simulado, "$.disponiveisAoFinal", codigos)).doesNotContain("CC128", "CC122");
		assertThat((String) JsonPath.read(simulado, "$.fluxo.semestres[0].disciplinas[0].estado")).isEqualTo("CURSADA");

		// Renomear sem mexer na seleção; depois voltar a ser o principal
		autenticado(json(put("/planejamentos/" + planoA), "{\"nome\": \"Plano Renomeado\"}"), aluno)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.planejamento.nome").value("Plano Renomeado"))
			.andExpect(jsonPath("$.planejamento.principal").value(false))
			.andExpect(jsonPath("$.planejamento.quantidadeDisciplinas").value(4));
		autenticado(json(put("/planejamentos/" + planoA), "{\"principal\": true}"), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.planejamento.principal").value(true));
		autenticado(get("/planejamentos/" + planoB), aluno).andExpect(jsonPath("$.planejamento.principal").value(false));
		autenticado(json(put("/planejamentos/" + planoB), "{\"nome\": \"Plano Renomeado\"}"), aluno)
			.andExpect(status().isConflict());

		// Trocar a seleção
		autenticado(json(put("/planejamentos/" + planoB), "{" + semestres(ids, List.of(List.of(), List.of("CC118")))
				+ "}"), aluno)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.planejamento.quantidadeSemestres").value(2))
			.andExpect(jsonPath("$.semestres[0].disciplinas", hasSize(0)))
			.andExpect(jsonPath("$.semestres[1].disciplinas[0].codigo").value("CC118"));

		// Desmarcar um pré-requisito depois de salvar: o plano continua salvo e aponta o problema
		autenticado(delete("/alunos/" + aluno.id() + "/disciplinas/" + ids.get("CC117")), aluno)
			.andExpect(status().isNoContent());
		autenticado(get("/planejamentos/" + planoA), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.planejamento.valido").value(false))
			.andExpect(jsonPath("$.problemas[0].codigo").value("CC122"))
			.andExpect(jsonPath("$.problemas[0].motivo").value("PRE_REQUISITOS_PENDENTES"))
			.andExpect(jsonPath("$.problemas[0].preRequisitosPendentes[0]").value("CC117"));
		marcar(aluno, ids.get("CC117"), "CURSADA");

		// Remover
		autenticado(delete("/planejamentos/" + planoA), aluno).andExpect(status().isNoContent());
		autenticado(get("/planejamentos/" + planoA), aluno).andExpect(status().isNotFound());
		autenticado(get("/alunos/" + aluno.id() + "/planejamentos"), aluno).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].nome").value("Plano B"));
	}

	@Test
	@DisplayName("Planejamento é só do próprio aluno; sem fluxo selecionado não dá para salvar")
	void permissoes() throws Exception {
		Sessao ana = alunoComFluxo();
		Sessao bruno = alunoComFluxo();
		long plano = ((Number) JsonPath.read(autenticado(json(post("/alunos/" + ana.id() + "/planejamentos"),
				"{\"nome\": \"Meu\", \"semestres\": []}"), ana)
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.planejamento.id")).longValue();

		autenticado(get("/planejamentos/" + plano), bruno).andExpect(status().isForbidden());
		autenticado(get("/planejamentos/" + plano + "/fluxograma"), bruno).andExpect(status().isForbidden());
		autenticado(json(put("/planejamentos/" + plano), "{\"nome\": \"Meu agora\"}"), bruno)
			.andExpect(status().isForbidden());
		autenticado(delete("/planejamentos/" + plano), bruno).andExpect(status().isForbidden());
		autenticado(get("/alunos/" + ana.id() + "/planejamentos"), bruno).andExpect(status().isForbidden());
		autenticado(get("/planejamentos/999999"), bruno).andExpect(status().isNotFound());

		Sessao semFluxo = novoAluno();
		autenticado(json(post("/alunos/" + semFluxo.id() + "/planejamentos"), "{\"nome\": \"X\", \"semestres\": []}"),
				semFluxo)
			.andExpect(status().isConflict());
	}

	@Test
	@DisplayName("HU21: previsão com semestres concluídos e planejados, créditos e o que falta")
	void previsao() throws Exception {
		Sessao aluno = alunoComFluxo();
		Map<String, Integer> ids = ids(aluno);
		for (String codigo : List.of("CC117", "CC118", "CC116")) {
			marcar(aluno, ids.get(codigo), "CURSADA");
		}
		String corpo = autenticado(json(post("/alunos/" + aluno.id() + "/planejamentos"), "{\"nome\": \"Previsão\", "
				+ semestres(ids, List.of(List.of("CC122", "CC123"), List.of("CC128"))) + "}"), aluno)
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		long plano = ((Number) JsonPath.read(corpo, "$.planejamento.id")).longValue();
		SemestreLetivo inicial = SemestreLetivo.parse(JsonPath.read(corpo, "$.planejamento.semestreInicial"));

		ResultActions previsao = autenticado(get("/planejamentos/" + plano + "/previsao"), aluno)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.planejamento.nome").value("Previsão"))
			.andExpect(jsonPath("$.conclusaoPrevista").value(inicial.somar(1).toString()))
			.andExpect(jsonPath("$.duracaoSemestres").value(3))
			.andExpect(jsonPath("$.quantidadeDisciplinas").value(6))
			.andExpect(jsonPath("$.completo").value(false))
			.andExpect(jsonPath("$.totais.creditosConcluidos").value(12))
			.andExpect(jsonPath("$.totais.creditosPlanejados").value(12))
			.andExpect(jsonPath("$.totais.creditosPendentes").value(132 - 24));
		// O semestre concluído (1º do fluxo) fica antes do semestre inicial
		assertThat(lista(previsao, "$.semestres[*].semestreLetivo")).containsExactly(inicial.somar(-1).toString(),
				inicial.toString(), inicial.somar(1).toString());
		assertThat(lista(previsao, "$.semestres[*].situacao")).containsExactly("CONCLUIDO", "PLANEJADO", "PLANEJADO");
		assertThat(lista(previsao, "$.semestres[*].quantidadeDisciplinas")).containsExactly(3, 2, 1);
		assertThat(lista(previsao, "$.semestres[*].creditos")).containsExactly(12, 8, 4);
		assertThat(lista(previsao, "$.obrigatoriasPendentes[*].codigo")).contains("CC119", "CC115")
			.doesNotContain("CC117", "CC122", "CC128");

		autenticado(get("/planejamentos/" + plano + "/previsao"), alunoComFluxo()).andExpect(status().isForbidden());
	}

	// --- apoio ---

	private Sessao alunoComFluxo() throws Exception {
		Sessao aluno = novoAluno();
		String cursos = autenticado(get("/cursos"), aluno).andReturn().getResponse().getContentAsString();
		long cursoId = ((Number) JsonPath.<List<Number>>read(cursos, "$[?(@.codigo == 'CC')].id").get(0)).longValue();
		String fluxos = autenticado(get("/cursos/" + cursoId + "/fluxos"), aluno).andReturn()
			.getResponse()
			.getContentAsString();
		long fluxoId = JsonPath.<List<Number>>read(fluxos, "$[?(@.nome == '2023.1')].id").get(0).longValue();
		autenticado(json(put("/alunos/" + aluno.id() + "/fluxo"), "{\"fluxoId\": " + fluxoId + "}"), aluno)
			.andExpect(status().isOk());
		return aluno;
	}

	private Sessao novoAluno() throws Exception {
		String matricula = "2097" + SEQUENCIA.incrementAndGet();
		String corpo = mvc
			.perform(json(post("/auth/registro"), """
					{"matricula": "%s", "nome": "Aluno %s", "email": "p%s@teste.dev", "senha": "senha123"}
					""".formatted(matricula, matricula, matricula)))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		Number id = JsonPath.read(corpo, "$.usuario.id");
		return new Sessao(id.longValue(), JsonPath.read(corpo, "$.token"));
	}

	private Map<String, Integer> ids(Sessao aluno) throws Exception {
		String corpo = autenticado(get("/alunos/" + aluno.id() + "/fluxograma"), aluno).andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		List<Map<String, Object>> todas = new ArrayList<>();
		todas.addAll(JsonPath.read(corpo, "$.fluxo.semestres[*].disciplinas[*]"));
		todas.addAll(JsonPath.read(corpo, "$.fluxo.optativas[*]"));
		todas.addAll(JsonPath.read(corpo, "$.fluxo.externas[*]"));
		Map<String, Integer> ids = new HashMap<>();
		for (Map<String, Object> d : todas) {
			ids.put((String) d.get("codigo"), ((Number) d.get("id")).intValue());
		}
		return ids;
	}

	private static Map<Integer, String> codigosPorId(Map<String, Integer> ids) {
		return ids.entrySet().stream().collect(Collectors.toMap(Map.Entry::getValue, Map.Entry::getKey));
	}

	private static List<String> codigos(String corpo, String caminho, Map<Integer, String> codigos) {
		List<Number> lidos = JsonPath.read(corpo, caminho);
		return lidos.stream().map(n -> codigos.get(n.intValue())).toList();
	}

	/** {@code "semestres": [{"disciplinas": [ids]}, ...]} a partir dos códigos. */
	private static String semestres(Map<String, Integer> ids, List<List<String>> porSemestre) {
		return "\"semestres\": [" + porSemestre.stream()
			.map(s -> "{\"disciplinas\": [" + s.stream().map(c -> String.valueOf(ids.get(c))).collect(
					Collectors.joining(", ")) + "]}")
			.collect(Collectors.joining(", ")) + "]";
	}

	private void marcar(Sessao aluno, long disciplinaId, String situacao) throws Exception {
		autenticado(json(put("/alunos/" + aluno.id() + "/disciplinas/" + disciplinaId),
				"{\"situacao\":\"" + situacao + "\"}"), aluno)
			.andExpect(status().isOk());
	}

	private ResultActions autenticado(MockHttpServletRequestBuilder requisicao, Sessao sessao) throws Exception {
		return mvc.perform(requisicao.header("Authorization", "Bearer " + sessao.token()));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder requisicao, String corpo) {
		return requisicao.contentType(MediaType.APPLICATION_JSON).content(corpo);
	}

	private static List<Object> lista(ResultActions resposta, String caminho) throws Exception {
		return JsonPath.read(resposta.andReturn().getResponse().getContentAsString(), caminho);
	}
}
