package br.aps.fluxograma.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import br.aps.fluxograma.PostgresEmbutidoConfig;
import br.aps.fluxograma.config.DadosDesenvolvimento;
import br.aps.fluxograma.model.Coordenador;
import br.aps.fluxograma.model.Curso;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.StatusFluxo;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.repository.UsuarioRepository;
import br.aps.fluxograma.service.ImportacaoFluxoService;
import br.aps.fluxograma.service.LeitorCsvFluxo;

/**
 * Criação de fluxo pela coordenação (HU03). Cada teste usa um curso próprio, com o seu
 * coordenador, para não mexer no curso CC usado pelos outros testes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles("dev")
class ApiCriacaoFluxoIntegracaoTest {

	private static final AtomicInteger SEQUENCIA = new AtomicInteger();

	/** Fluxo pequeno com pré-requisito interno, externo declarado (EXT:) e não encontrado. */
	static final String CSV_BASE = """
			codigo;nome;semestre;creditos;carga_horaria;pre_requisitos;optativa
			AA101;Algoritmos;1;4;64;;Não
			AA102;Estruturas de Dados;2;4;64;AA101,EXT:MT01;Não
			AA103;Projeto Integrador;2;6;96;ZZ999;Não
			OP01;Tópicos Especiais;99;4;64;AA101;Sim
			""";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private CursoRepository cursoRepository;

	@Autowired
	private UsuarioRepository usuarioRepository;

	@Autowired
	private PasswordEncoder codificador;

	@Autowired
	private ImportacaoFluxoService importacao;

	private record Sessao(long id, String token) {
	}

	private Curso curso;

	private Sessao coordenador;

	@BeforeEach
	void cursoComCoordenador() throws Exception {
		int n = SEQUENCIA.incrementAndGet();
		String sufixo = System.nanoTime() % 1_000_000 + "-" + n;
		curso = cursoRepository.save(new Curso("T" + sufixo, "Curso de teste " + sufixo));
		String email = "coord" + sufixo + "@teste.dev";
		usuarioRepository.save(new Coordenador(email, "Coordenação " + sufixo, codificador.encode("senha123"), curso));
		coordenador = login(email, "senha123");
	}

	@Test
	@DisplayName("HU03: criar do zero nasce rascunho, com semestres vazios, e só a coordenação vê")
	void criarDoZero() throws Exception {
		String corpo = autenticado(json(post(fluxos()), novoFluxo("2027.1", "2027.1", 8, 16, null)), coordenador)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.nome").value("2027.1"))
			.andExpect(jsonPath("$.vigenciaInicio").value("2027.1"))
			.andExpect(jsonPath("$.status").value("RASCUNHO"))
			.andExpect(jsonPath("$.rotulo").value("RASCUNHO"))
			.andExpect(jsonPath("$.curso.id").value(curso.getId()))
			.andExpect(jsonPath("$.creditosOptativosExigidos").value(16))
			.andExpect(jsonPath("$.semestres", hasSize(8)))
			.andExpect(jsonPath("$.semestres[7].numero").value(8))
			.andExpect(jsonPath("$.semestres[0].disciplinas", hasSize(0)))
			.andExpect(jsonPath("$.optativas", hasSize(0)))
			.andReturn()
			.getResponse()
			.getContentAsString();
		long fluxoId = ((Number) JsonPath.read(corpo, "$.id")).longValue();

		autenticado(get(fluxos()), coordenador).andExpect(jsonPath("$[?(@.id == " + fluxoId + ")]", hasSize(1)));

		Sessao aluno = login(DadosDesenvolvimento.ALUNO_MATRICULA, DadosDesenvolvimento.ALUNO_SENHA);
		autenticado(get(fluxos()), aluno).andExpect(jsonPath("$", hasSize(0)));
		autenticado(get("/fluxos/" + fluxoId), aluno).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("HU03: nome repetido no curso dá 409; dados inválidos dão 400 com o campo")
	void validacoes() throws Exception {
		autenticado(json(post(fluxos()), novoFluxo("2027.1", "2027.1", 8, 0, null)), coordenador)
			.andExpect(status().isCreated());
		autenticado(json(post(fluxos()), novoFluxo(" 2027.1 ", "2027.2", 8, 0, null)), coordenador)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes[0].campo").value("nome"));

		ResultActions invalido = autenticado(json(post(fluxos()), novoFluxo("", "2027.3", 0, -1, null)), coordenador)
			.andExpect(status().isBadRequest());
		assertThat(campos(invalido)).contains("nome", "vigenciaInicio", "quantidadeSemestres",
				"creditosOptativosExigidos");
	}

	@Test
	@DisplayName("HU03: duplicar copia semestres, disciplinas, ordem e pré-requisitos sem alterar a base")
	void duplicar() throws Exception {
		Fluxo base = importacao.criarFluxo(curso, "2023.1", "2023.1", 4, StatusFluxo.PUBLICADO,
				LeitorCsvFluxo.ler(CSV_BASE));

		String corpo = autenticado(json(post(fluxos()), novoFluxo("2027.1", "2027.1", 4, 8, base.getId())),
				coordenador)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("RASCUNHO"))
			.andExpect(jsonPath("$.creditosOptativosExigidos").value(8))
			// A base tem 2 semestres; os 2 a mais pedidos vêm vazios
			.andExpect(jsonPath("$.semestres", hasSize(4)))
			.andExpect(jsonPath("$.semestres[3].disciplinas", hasSize(0)))
			.andExpect(jsonPath("$.optativas[0].codigo").value("OP01"))
			.andExpect(jsonPath("$.externas", hasSize(2)))
			.andReturn()
			.getResponse()
			.getContentAsString();
		long copiaId = ((Number) JsonPath.read(corpo, "$.id")).longValue();
		assertThat(copiaId).isNotEqualTo(base.getId());

		Map<String, Map<String, Object>> copia = porCodigo(corpo);
		assertThat(copia.keySet()).containsExactlyInAnyOrder("AA101", "AA102", "AA103", "OP01", "MT01", "ZZ999");
		assertThat(copia.get("AA102").get("semestre")).isEqualTo(2);
		assertThat(copia.get("ZZ999").get("pendente")).isEqualTo(true);
		assertThat(copia.get("MT01").get("pendente")).isEqualTo(false);
		assertThat(codigosDosRequisitos(copia, "AA102")).containsExactlyInAnyOrder("AA101", "MT01");
		assertThat(codigosDosRequisitos(copia, "OP01")).containsExactly("AA101");
		// Os pré-requisitos apontam para as cópias, não para as disciplinas da base
		String original = autenticado(get("/fluxos/" + base.getId()), coordenador).andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(porCodigo(original).get("AA101").get("id")).isNotEqualTo(copia.get("AA101").get("id"));
		assertThat(porCodigo(original)).hasSize(6);

		// Painel do coordenador: datas e "a partir da Matriz 2023.1" só no duplicado
		autenticado(get(fluxos()), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.id == " + copiaId + ")].fluxoBaseNome").value("2023.1"))
			.andExpect(jsonPath("$[?(@.id == " + copiaId + ")].criadoEm").isNotEmpty())
			.andExpect(jsonPath("$[?(@.id == " + copiaId + ")].atualizadoEm").isNotEmpty())
			.andExpect(jsonPath("$[?(@.id == " + base.getId() + ")].fluxoBaseNome").isEmpty());
	}

	@Test
	@DisplayName("HU01/HU03: só a coordenação do curso ou o admin criam; base precisa ser do mesmo curso")
	void autorizacao() throws Exception {
		String corpo = novoFluxo("2027.1", "2027.1", 8, 0, null);
		Sessao outroCoordenador = login(DadosDesenvolvimento.COORDENADOR_EMAIL,
				DadosDesenvolvimento.COORDENADOR_SENHA);
		autenticado(json(post(fluxos()), corpo), outroCoordenador).andExpect(status().isForbidden());
		Sessao aluno = login(DadosDesenvolvimento.ALUNO_MATRICULA, DadosDesenvolvimento.ALUNO_SENHA);
		autenticado(json(post(fluxos()), corpo), aluno).andExpect(status().isForbidden());
		mvc.perform(json(post(fluxos()), corpo)).andExpect(status().isUnauthorized());
		autenticado(json(post("/cursos/999999/fluxos"), corpo), coordenador).andExpect(status().isNotFound());

		Sessao admin = login(DadosDesenvolvimento.ADMIN_EMAIL, DadosDesenvolvimento.ADMIN_SENHA);
		autenticado(json(post(fluxos()), corpo), admin).andExpect(status().isCreated());

		// Base de outro curso (o 2023.1 do curso CC)
		String cursos = autenticado(get("/cursos"), admin).andReturn().getResponse().getContentAsString();
		long cc = ((Number) JsonPath.<List<Number>>read(cursos, "$[?(@.codigo == 'CC')].id").get(0)).longValue();
		String fluxosCc = autenticado(get("/cursos/" + cc + "/fluxos"), admin).andReturn()
			.getResponse()
			.getContentAsString();
		long fluxoCc = ((Number) JsonPath.<List<Number>>read(fluxosCc, "$[?(@.nome == '2023.1')].id").get(0))
			.longValue();
		autenticado(json(post(fluxos()), novoFluxo("2028.1", "2028.1", 8, 0, fluxoCc)), coordenador)
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.detalhes[0].campo").value("baseFluxoId"));
	}

	@Test
	@DisplayName("HU03: validar o CSV mostra a pré-visualização, erros e avisos por linha, sem gravar")
	void validarCsv() throws Exception {
		String csv = CSV_BASE + "AA104;;3;4;64;;Não\nAA105;Redes;3;quatro;64;;Talvez\n";
		autenticado(upload("/importacao/validacao", csv), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.totalLinhas").value(6))
			.andExpect(jsonPath("$.linhasComErro").value(2))
			.andExpect(jsonPath("$.linhasValidas").value(4))
			.andExpect(jsonPath("$.linhasComAviso").value(1))
			.andExpect(jsonPath("$.podeImportar").value(false))
			.andExpect(jsonPath("$.disciplinas", hasSize(4)))
			.andExpect(jsonPath("$.disciplinas[1].linha").value(3))
			.andExpect(jsonPath("$.disciplinas[1].codigo").value("AA102"))
			.andExpect(jsonPath("$.disciplinas[1].cargaHoraria").value(64))
			.andExpect(jsonPath("$.disciplinas[1].preRequisitos[1]").value("EXT:MT01"))
			.andExpect(jsonPath("$.disciplinas[3].optativa").value(true))
			.andExpect(jsonPath("$.erros[0].linha").value(6))
			.andExpect(jsonPath("$.erros[0].campo").value("nome"))
			.andExpect(jsonPath("$.erros[?(@.linha == 7)].campo", containsInAnyOrder("creditos", "optativa")))
			.andExpect(jsonPath("$.avisos[0].linha").value(4))
			.andExpect(jsonPath("$.avisos[0].mensagem").value("Pré-requisito ZZ999 não existe no arquivo"));

		autenticado(upload("/importacao/validacao", CSV_BASE), coordenador)
			.andExpect(jsonPath("$.podeImportar").value(true))
			.andExpect(jsonPath("$.linhasValidas").value(4));
		// Nada foi gravado
		autenticado(get(fluxos()), coordenador).andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	@DisplayName("HU03: arquivo ausente, vazio, fora de UTF-8 ou maior que 5 MB é recusado")
	void arquivoInvalido() throws Exception {
		autenticado(multipart(fluxos() + "/importacao/validacao"), coordenador).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detalhes[0].campo").value("arquivo"));
		autenticado(upload("/importacao/validacao", ""), coordenador).andExpect(status().isBadRequest());

		byte[] latin1 = (CSV_BASE + "AA106;Computação Gráfica;3;4;64;;Não\n").getBytes(StandardCharsets.ISO_8859_1);
		autenticado(multipart(fluxos() + "/importacao/validacao").file(arquivo(latin1)), coordenador)
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.erro").value("O arquivo precisa estar em UTF-8"));

		byte[] grande = new byte[5 * 1024 * 1024 + 1];
		Arrays.fill(grande, (byte) 'a');
		autenticado(multipart(fluxos() + "/importacao/validacao").file(arquivo(grande)), coordenador)
			.andExpect(status().isContentTooLarge());

		autenticado(json(post(fluxos() + "/importacao/validacao"), "{}"), coordenador)
			.andExpect(status().isUnsupportedMediaType())
			.andExpect(jsonPath("$.erro").value("Envie o corpo como multipart/form-data"));

		Sessao outroCoordenador = login(DadosDesenvolvimento.COORDENADOR_EMAIL,
				DadosDesenvolvimento.COORDENADOR_SENHA);
		autenticado(upload("/importacao/validacao", CSV_BASE), outroCoordenador).andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("HU03: importar CSV cria rascunho com créditos, carga horária e pré-requisitos; não encontrado vira externa pendente")
	void importarCsv() throws Exception {
		String corpo = autenticado(importacao(CSV_BASE, "2027.1", "2027.1", "12", "3"), coordenador)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("RASCUNHO"))
			.andExpect(jsonPath("$.creditosOptativosExigidos").value(12))
			// O CSV usa 2 semestres; o 3º pedido vem vazio
			.andExpect(jsonPath("$.semestres", hasSize(3)))
			.andExpect(jsonPath("$.semestres[1].disciplinas[*].codigo", contains("AA102", "AA103")))
			.andReturn()
			.getResponse()
			.getContentAsString();
		Map<String, Map<String, Object>> disciplinas = porCodigo(corpo);
		assertThat(disciplinas.get("AA103").get("creditos")).isEqualTo(6);
		assertThat(disciplinas.get("AA103").get("cargaHoraria")).isEqualTo(96);
		assertThat(codigosDosRequisitos(disciplinas, "AA102")).containsExactlyInAnyOrder("AA101", "MT01");
		assertThat(disciplinas.get("ZZ999")).containsEntry("tipo", "EXTERNA").containsEntry("pendente", true);
		assertThat(disciplinas.get("MT01")).containsEntry("tipo", "EXTERNA").containsEntry("pendente", false);

		// Sem quantidade de semestres: só os do CSV
		autenticado(importacao(CSV_BASE, "2028.1", "2028.1", "0", null), coordenador).andExpect(status().isCreated())
			.andExpect(jsonPath("$.semestres", hasSize(2)));
		// Nome repetido
		autenticado(importacao(CSV_BASE, "2027.1", "2029.1", "0", null), coordenador).andExpect(status().isConflict());
		autenticado(get(fluxos()), coordenador).andExpect(jsonPath("$", hasSize(2)));
	}

	@Test
	@DisplayName("HU03: CSV com erro de formato dá 422 com linha e campo, e nada é criado")
	void importarCsvInvalido() throws Exception {
		autenticado(importacao(CSV_BASE + "AA104;Redes;3;x;64;;Não\n", "2027.1", "2027.1", "0", null), coordenador)
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.erro").value("Arquivo CSV inválido. Nenhuma disciplina foi cadastrada."))
			.andExpect(jsonPath("$.detalhes[0].linha").value(6))
			.andExpect(jsonPath("$.detalhes[0].campo").value("creditos"));

		ResultActions semNome = autenticado(importacao(CSV_BASE, "", "2027.9", "-1", null), coordenador)
			.andExpect(status().isBadRequest());
		assertThat(campos(semNome)).contains("nome", "vigenciaInicio", "creditosOptativosExigidos");

		autenticado(get(fluxos()), coordenador).andExpect(jsonPath("$", hasSize(0)));
		Sessao outroCoordenador = login(DadosDesenvolvimento.COORDENADOR_EMAIL,
				DadosDesenvolvimento.COORDENADOR_SENHA);
		autenticado(importacao(CSV_BASE, "2027.1", "2027.1", "0", null), outroCoordenador)
			.andExpect(status().isForbidden());
	}

	private MockMultipartHttpServletRequestBuilder importacao(String csv, String nome, String vigencia,
			String optativos, String semestres) {
		MockMultipartHttpServletRequestBuilder requisicao = upload("/importacao", csv).param("nome", nome)
			.param("vigenciaInicio", vigencia)
			.param("creditosOptativosExigidos", optativos);
		return semestres == null ? requisicao : requisicao.param("quantidadeSemestres", semestres);
	}

	private MockMultipartHttpServletRequestBuilder upload(String caminho, String csv) {
		return multipart(fluxos() + caminho).file(arquivo(csv.getBytes(StandardCharsets.UTF_8)));
	}

	private static MockMultipartFile arquivo(byte[] conteudo) {
		return new MockMultipartFile("arquivo", "matriz.csv", "text/csv", conteudo);
	}

	private String fluxos() {
		return "/cursos/" + curso.getId() + "/fluxos";
	}

	private static String novoFluxo(String nome, String vigencia, int semestres, int optativos, Long base) {
		return """
				{"nome": "%s", "vigenciaInicio": "%s", "quantidadeSemestres": %d,
				 "creditosOptativosExigidos": %d, "baseFluxoId": %s}
				""".formatted(nome, vigencia, semestres, optativos, base);
	}

	/** Todas as disciplinas do fluxo (semestres, optativas e externas) pelo código. */
	static Map<String, Map<String, Object>> porCodigo(String fluxo) {
		List<Map<String, Object>> todas = JsonPath.read(fluxo, "$..disciplinas[*]");
		todas.addAll(JsonPath.read(fluxo, "$.optativas[*]"));
		todas.addAll(JsonPath.read(fluxo, "$.externas[*]"));
		return todas.stream().collect(Collectors.toMap(d -> (String) d.get("codigo"), d -> d));
	}

	@SuppressWarnings("unchecked")
	static List<String> codigosDosRequisitos(Map<String, Map<String, Object>> disciplinas, String codigo) {
		Map<Number, String> codigoPorId = disciplinas.values()
			.stream()
			.collect(Collectors.toMap(d -> ((Number) d.get("id")).longValue(), d -> (String) d.get("codigo")));
		return ((List<Number>) disciplinas.get(codigo).get("preRequisitos")).stream()
			.map(id -> codigoPorId.get(id.longValue()))
			.toList();
	}

	private static List<String> campos(ResultActions resposta) throws Exception {
		return JsonPath.read(resposta.andReturn().getResponse().getContentAsString(), "$.detalhes[*].campo");
	}

	private Sessao login(String login, String senha) throws Exception {
		String corpo = mvc
			.perform(json(post("/auth/login"), "{\"login\": \"%s\", \"senha\": \"%s\"}".formatted(login, senha)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		Number id = JsonPath.read(corpo, "$.usuario.id");
		return new Sessao(id.longValue(), JsonPath.read(corpo, "$.token"));
	}

	private ResultActions autenticado(AbstractMockHttpServletRequestBuilder<?> requisicao, Sessao sessao)
			throws Exception {
		return mvc.perform(requisicao.header("Authorization", "Bearer " + sessao.token()));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder requisicao, String corpo) {
		return requisicao.contentType(MediaType.APPLICATION_JSON).content(corpo);
	}
}
