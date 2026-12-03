package br.aps.fluxograma.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.aps.fluxograma.dto.CriacaoFluxoDtos.NovoFluxoRequest;
import br.aps.fluxograma.dto.FluxoDtos.FluxoDetalhe;
import br.aps.fluxograma.security.UsuarioAutenticado;
import br.aps.fluxograma.service.CriacaoFluxoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** Criação de fluxo pela coordenação do curso ou pelo admin institucional (403 em outro curso). */
@RestController
@RequestMapping("/cursos/{cursoId}/fluxos")
@PreAuthorize("hasAnyRole('COORDENADOR', 'ADMIN_INSTITUCIONAL')")
@Tag(name = "Fluxos (coordenação)", description = "HU03")
public class CriacaoFluxoController {

	private final CriacaoFluxoService criacaoFluxoService;

	public CriacaoFluxoController(CriacaoFluxoService criacaoFluxoService) {
		this.criacaoFluxoService = criacaoFluxoService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Criar rascunho do zero ou duplicando um fluxo do curso (baseFluxoId); 409 se o nome já existe")
	public FluxoDetalhe criar(@PathVariable Long cursoId, @Valid @RequestBody NovoFluxoRequest requisicao,
			@AuthenticationPrincipal Jwt jwt) {
		return criacaoFluxoService.criar(cursoId, requisicao, UsuarioAutenticado.de(jwt));
	}
}
