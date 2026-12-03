package br.aps.fluxograma.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import br.aps.fluxograma.dto.OfertaDtos.OfertasRequest;
import br.aps.fluxograma.dto.OfertaDtos.OfertasResposta;
import br.aps.fluxograma.security.UsuarioAutenticado;
import br.aps.fluxograma.service.OfertaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * Oferta do período pela coordenação do curso ou pelo admin (HU05). A visão do aluno (só durante o
 * período aberto, HU14) é a T17.
 */
@RestController
@PreAuthorize("hasAnyRole('COORDENADOR', 'ADMIN_INSTITUCIONAL')")
@Tag(name = "Ofertas (coordenação)", description = "HU05")
public class OfertaController {

	private final OfertaService ofertaService;

	public OfertaController(OfertaService ofertaService) {
		this.ofertaService = ofertaService;
	}

	@GetMapping("/periodos-matricula/{id}/fluxos/{fluxoId}/ofertas")
	@Operation(summary = "Ofertas do período para as disciplinas do fluxo")
	public OfertasResposta listar(@PathVariable Long id, @PathVariable Long fluxoId, @AuthenticationPrincipal Jwt jwt) {
		return ofertaService.listar(id, fluxoId, UsuarioAutenticado.de(jwt));
	}

	@PutMapping("/periodos-matricula/{id}/fluxos/{fluxoId}/ofertas")
	@Operation(summary = "Substituir o conjunto de ofertas do fluxo no período (422 se faltar horário/carga flexível "
			+ "ou responsável, com um detalhe por campo)")
	public OfertasResposta substituir(@PathVariable Long id, @PathVariable Long fluxoId,
			@Valid @RequestBody OfertasRequest requisicao, @AuthenticationPrincipal Jwt jwt) {
		return ofertaService.substituir(id, fluxoId, requisicao.ofertas(), UsuarioAutenticado.de(jwt));
	}
}
