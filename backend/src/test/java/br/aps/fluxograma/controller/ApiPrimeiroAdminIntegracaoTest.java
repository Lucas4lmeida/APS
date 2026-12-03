package br.aps.fluxograma.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import br.aps.fluxograma.PostgresEmbutidoConfig;

/** T04 (HU22): instalação limpa já tem um admin institucional, criado pela migração V2_04. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles("dev")
class ApiPrimeiroAdminIntegracaoTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	@DisplayName("A migração cria um único admin, que entra com o e-mail e a senha configurados")
	void primeiroAdmin() throws Exception {
		Integer admins = jdbc.queryForObject("""
				select count(*) from usuario u join admin_institucional a on a.usuario_id = u.id
				where u.papel = 'ADMIN_INSTITUCIONAL'
				""", Integer.class);
		assertThat(admins).isEqualTo(1);
		assertThat(jdbc.queryForObject(
				"select count(*) from flyway_schema_history where version = '2.04' and success", Integer.class))
			.isEqualTo(1);

		mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"login\": \"ADMIN@aps.dev\", \"senha\": \"admin123\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.usuario.papel").value("ADMIN_INSTITUCIONAL"))
			.andExpect(jsonPath("$.usuario.nome").value("Admin Institucional"));
	}
}
