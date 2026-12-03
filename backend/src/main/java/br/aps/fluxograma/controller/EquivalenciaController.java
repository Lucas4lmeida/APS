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

import br.aps.fluxograma.dto.EquivalenciaDtos.AlterarEquivalenciaRequest;
import br.aps.fluxograma.dto.EquivalenciaDtos.EquivalenciaResposta;
import br.aps.fluxograma.dto.EquivalenciaDtos.NovaEquivalenciaRequest;
import br.aps.fluxograma.dto.EquivalenciaDtos.PaginaEquivalencias;
import br.aps.fluxograma.security.UsuarioAutenticado;
import br.aps.fluxograma.service.EquivalenciaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** Equivalências entre fluxos do curso: coordenação do curso ou admin institucional (403 nos outros). */
@RestController
@PreAuthorize("hasAnyRole('COORDENADOR', 'ADMIN_INSTITUCIONAL')")
@Tag(name = "Equivalências (coordenação)", description = "HU04")
public class EquivalenciaController {

	private final EquivalenciaService equivalenciaService;

	public EquivalenciaController(EquivalenciaService equivalenciaService) {
		this.equivalenciaService = equivalenciaService;
	}

	@GetMapping("/fluxos/{id}/equivalencias")
	@Operation(summary = "Equivalências entre dois fluxos, com busca por código ou nome e paginação (pagina começa em 0)")
	public PaginaEquivalencias entreFluxos(@PathVariable Long id, @RequestParam Long outroFluxo,
			@RequestParam(required = false) String busca, @RequestParam(defaultValue = "0") int pagina,
			@RequestParam(defaultValue = "" + EquivalenciaService.TAMANHO_PADRAO) int tamanho,
			@AuthenticationPrincipal Jwt jwt) {
		return equivalenciaService.entreFluxos(id, outroFluxo, busca, pagina, tamanho, UsuarioAutenticado.de(jwt));
	}

	@GetMapping("/disciplinas/{id}/equivalencias")
	@Operation(summary = "Equivalências de uma disciplina")
	public List<EquivalenciaResposta> daDisciplina(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		return equivalenciaService.daDisciplina(id, UsuarioAutenticado.de(jwt));
	}

	@PostMapping("/disciplinas/{id}/equivalencias")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Cadastrar equivalência (409 se repetida em qualquer ordem ou do mesmo fluxo)")
	public EquivalenciaResposta cadastrar(@PathVariable Long id, @Valid @RequestBody NovaEquivalenciaRequest requisicao,
			@AuthenticationPrincipal Jwt jwt) {
		return equivalenciaService.cadastrar(id, requisicao.equivalenteId(), UsuarioAutenticado.de(jwt));
	}

	@PutMapping("/disciplinas/{id}/equivalencias/{equivalenteId}")
	@Operation(summary = "Editar: troca o par por outro numa transação só (mesmas regras do cadastro)")
	public EquivalenciaResposta alterar(@PathVariable Long id, @PathVariable Long equivalenteId,
			@Valid @RequestBody AlterarEquivalenciaRequest requisicao, @AuthenticationPrincipal Jwt jwt) {
		return equivalenciaService.alterar(id, equivalenteId, requisicao.disciplinaId(), requisicao.equivalenteId(),
				UsuarioAutenticado.de(jwt));
	}

	@DeleteMapping("/disciplinas/{id}/equivalencias/{equivalenteId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Remover equivalência (em qualquer ordem do par)")
	public void remover(@PathVariable Long id, @PathVariable Long equivalenteId, @AuthenticationPrincipal Jwt jwt) {
		equivalenciaService.remover(id, equivalenteId, UsuarioAutenticado.de(jwt));
	}
}
