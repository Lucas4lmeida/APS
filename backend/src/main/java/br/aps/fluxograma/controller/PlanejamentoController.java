package br.aps.fluxograma.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.aps.fluxograma.dto.ConflitoDtos.ConflitosResposta;
import br.aps.fluxograma.dto.PlanejamentoDtos.AtualizarPlanejamentoRequest;
import br.aps.fluxograma.dto.PlanejamentoDtos.CriarPlanejamentoRequest;
import br.aps.fluxograma.dto.PlanejamentoDtos.PlanejamentoDetalhe;
import br.aps.fluxograma.dto.PlanejamentoDtos.PlanejamentoFluxograma;
import br.aps.fluxograma.dto.PlanejamentoDtos.PlanejamentoResumo;
import br.aps.fluxograma.dto.PlanejamentoDtos.PrevisaoFormatura;
import br.aps.fluxograma.security.UsuarioAutenticado;
import br.aps.fluxograma.service.ConflitoService;
import br.aps.fluxograma.service.PlanejamentoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** Planejamentos do aluno: só o próprio aluno acessa (403 para outro aluno). */
@RestController
@PreAuthorize("hasRole('ALUNO')")
@Tag(name = "Planejamentos", description = "HU10, HU11, HU15, HU16, HU17, HU21")
public class PlanejamentoController {

	private final PlanejamentoService planejamentoService;

	private final ConflitoService conflitoService;

	public PlanejamentoController(PlanejamentoService planejamentoService, ConflitoService conflitoService) {
		this.planejamentoService = planejamentoService;
		this.conflitoService = conflitoService;
	}

	@GetMapping("/alunos/{id}/planejamentos")
	@Operation(summary = "Listar planejamentos (principal primeiro) com conclusão prevista, créditos e datas")
	public List<PlanejamentoResumo> listar(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		UsuarioAutenticado.de(jwt).exigirProprioAluno(id);
		return planejamentoService.listar(id);
	}

	@PostMapping("/alunos/{id}/planejamentos")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Salvar um planejamento no fluxo atual (409 se alguma disciplina não puder entrar no semestre)")
	public PlanejamentoDetalhe criar(@PathVariable Long id, @Valid @RequestBody CriarPlanejamentoRequest requisicao,
			@AuthenticationPrincipal Jwt jwt) {
		UsuarioAutenticado.de(jwt).exigirProprioAluno(id);
		return planejamentoService.criar(id, requisicao);
	}

	@GetMapping("/planejamentos/{id}")
	@Operation(summary = "Abrir um planejamento: disciplinas por semestre simulado e seleções que deixaram de valer")
	public PlanejamentoDetalhe abrir(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		return planejamentoService.abrir(id, UsuarioAutenticado.de(jwt));
	}

	@PutMapping("/planejamentos/{id}")
	@Operation(summary = "Alterar nome, semestres ou principal (campos ausentes ficam como estão); confirmarSelecao dá 409 se houver conflito de horário")
	public PlanejamentoDetalhe atualizar(@PathVariable Long id,
			@Valid @RequestBody AtualizarPlanejamentoRequest requisicao, @AuthenticationPrincipal Jwt jwt) {
		return planejamentoService.atualizar(id, UsuarioAutenticado.de(jwt), requisicao);
	}

	@DeleteMapping("/planejamentos/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Remover o planejamento")
	public void remover(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		planejamentoService.remover(id, UsuarioAutenticado.de(jwt));
	}

	@GetMapping("/planejamentos/{id}/fluxograma")
	@Operation(summary = "Fluxograma simulado: disponíveis, selecionadas e liberadas em cada semestre simulado")
	public PlanejamentoFluxograma fluxograma(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		return planejamentoService.fluxograma(id, UsuarioAutenticado.de(jwt));
	}

	@GetMapping("/planejamentos/{id}/previsao")
	@Operation(summary = "Previsão de formatura: conclusão prevista, percurso por semestre e créditos pendentes")
	public PrevisaoFormatura previsao(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		return planejamentoService.previsao(id, UsuarioAutenticado.de(jwt));
	}

	@GetMapping("/planejamentos/{id}/conflitos")
	@Operation(summary = "Conflitos de horário do semestre que cai no período: entre disciplinas e com horários indisponíveis")
	public ConflitosResposta conflitos(@PathVariable Long id, @RequestParam Long periodoId,
			@AuthenticationPrincipal Jwt jwt) {
		return conflitoService.listar(id, periodoId, UsuarioAutenticado.de(jwt));
	}
}
